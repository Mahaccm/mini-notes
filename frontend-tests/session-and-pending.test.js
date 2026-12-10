const test = require("node:test");
const assert = require("node:assert");
const { open, response, page, settle, deferred } = require("./harness");

const NOTE = { id: 7, title: "Old title", description: "Old text" };

// A fake server with a session that can expire and a CSRF token that is rotated by login.
function fakeServer({ items = [NOTE], pageExtra = {} } = {}) {
  const server = { expired: false, password: "right-password", save: null };
  server.handler = (c, w) => {
    const setToken = (t) => (w.document.cookie = `XSRF-TOKEN=${t}; path=/`);
    if (c.url === "/login.html") { setToken("token-before-login"); return response(200); }
    if (c.url === "/api/auth/login") {
      if (c.body.get("password") !== server.password) return response(401, {});
      server.expired = false;
      w.document.cookie = "XSRF-TOKEN=; path=/; max-age=0"; // like Spring: old token discarded
      return response(200, {});
    }
    if (server.expired) return response(401, { message: "Please log in" });
    if (c.url === "/api/auth/me") {
      if (!w.document.cookie.includes("XSRF-TOKEN=")) setToken("token-after-login");
      return response(200, { username: "demo" });
    }
    if (c.method === "GET") return response(200, page(items, pageExtra));
    return server.save ? server.save(c) : response(c.method === "POST" ? 201 : 200, {});
  };
  return server;
}

async function setup(options) {
  const server = fakeServer(options);
  const app = await open("index.html", ["common.js", "script.js"], server.handler);
  const writes = () => app.calls.filter((c) => c.url.startsWith("/api/notes") && c.method !== "GET");
  const submit = async () => {
    app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
    await settle();
  };
  const type = (title, description) => {
    app.$("title").value = title;
    app.$("description").value = description;
  };
  const edit = () => app.$("notes-list").querySelector("button.secondary").click();
  const relogin = async (password) => {
    app.$("relogin-username").value = "demo";
    app.$("relogin-password").value = password;
    app.$("relogin-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
    await settle();
  };
  const assertDraft = (title, description) => {
    assert.equal(app.$("title").value, title);
    assert.equal(app.$("description").value, description);
  };
  return { server, app, writes, submit, type, edit, relogin, assertDraft };
}

// ---------- session expiry ----------

test("401 during create preserves the draft and shows an accessible dialog", async () => {
  const t = await setup();
  t.type("Unsaved title", "Unsaved text");
  t.server.expired = true;
  await t.submit();

  const dialog = t.app.$("relogin-dialog");
  assert.equal(dialog.open, true);
  assert.equal(t.app.$(dialog.getAttribute("aria-labelledby")).textContent, "Session expired — sign in again");
  assert.deepEqual(t.app.navigations, []);
  t.assertDraft("Unsaved title", "Unsaved text");
  assert.equal(t.app.$("submit-btn").textContent, "Add Note");
});

test("401 during save preserves draft, edit mode and note id; retry updates the same note", async () => {
  const t = await setup();
  t.edit();
  t.type("Edited title", "Edited text");
  t.server.expired = true;
  await t.submit();

  assert.equal(t.app.$("relogin-dialog").open, true);
  t.assertDraft("Edited title", "Edited text");
  assert.equal(t.app.$("submit-btn").textContent, "Update Note");
  assert.equal(t.app.hidden("cancel-btn"), false);

  await t.relogin("right-password");
  assert.equal(t.app.$("submit-btn").textContent, "Update Note");
  await t.submit();
  const last = t.writes().at(-1);
  assert.equal(last.method, "PUT");
  assert.equal(last.url, "/api/notes/7");
  assert.deepEqual(JSON.parse(last.body), { title: "Edited title", description: "Edited text" });
});

test("failed re-login keeps the dialog open and preserves the draft", async () => {
  const t = await setup();
  t.type("Keep", "this");
  t.server.expired = true;
  await t.submit();
  await t.relogin("wrong-password");

  assert.equal(t.app.$("relogin-dialog").open, true);
  assert.match(t.app.$("relogin-error").textContent, /Incorrect username or password/);
  assert.equal(t.app.$("relogin-password").value, "");
  assert.equal(t.app.$("relogin-btn").disabled, false);
  t.assertDraft("Keep", "this");
});

test("cancelling re-login preserves the draft and edit mode; saving again re-opens the dialog", async () => {
  const t = await setup();
  t.edit();
  t.type("Keep", "this");
  t.server.expired = true;
  await t.submit();
  t.app.$("relogin-cancel").click();

  assert.equal(t.app.$("relogin-dialog").open, false);
  t.assertDraft("Keep", "this");
  assert.equal(t.app.$("submit-btn").textContent, "Update Note");
  assert.equal(t.app.$("submit-btn").disabled, false);
  assert.match(t.app.$("message").textContent, /still signed out/);

  await t.submit();
  assert.equal(t.app.$("relogin-dialog").open, true);
  t.assertDraft("Keep", "this");
});

test("successful re-login refreshes CSRF before and after, never resubmits, and allows an explicit retry", async () => {
  const t = await setup();
  t.type("Draft", "body");
  t.server.expired = true;
  await t.submit();
  const callsBefore = t.app.calls.length;

  await t.relogin("right-password");

  const flow = t.app.calls.slice(callsBefore);
  assert.deepEqual(flow.slice(0, 3).map((c) => `${c.method} ${c.url}`),
    ["GET /login.html", "POST /api/auth/login", "GET /api/auth/me"]);
  assert.equal(flow[1].headers["X-XSRF-TOKEN"], "token-before-login");
  assert.equal(t.app.$("relogin-dialog").open, false);
  assert.equal(t.app.$("relogin-password").value, "");
  assert.equal(t.writes().length, 1, "the failed POST must not be replayed");
  t.assertDraft("Draft", "body");
  assert.match(t.app.$("message").textContent, /draft is still here/);

  await t.submit();
  assert.equal(t.writes().length, 2);
  assert.equal(t.writes()[1].headers["X-XSRF-TOKEN"], "token-after-login");
  t.assertDraft("", "");
  assert.match(t.app.$("message").textContent, /Note added/);
});

test("nothing is written to browser storage during expiry and re-login", async () => {
  const t = await setup();
  t.type("Private title", "Private text");
  t.server.expired = true;
  await t.submit();
  await t.relogin("wrong-password");
  await t.relogin("right-password");
  assert.equal(t.app.w.localStorage.length, 0);
  assert.equal(t.app.w.sessionStorage.length, 0);
  assert.deepEqual(t.app.logs, []);
});

test("403 (stale CSRF token) on save keeps the draft and fetches a fresh token without resubmitting", async () => {
  const t = await setup();
  t.server.save = () => response(403, {});
  t.type("Draft", "body");
  await t.submit();
  t.assertDraft("Draft", "body");
  assert.equal(t.app.calls.filter((c) => c.url === "/login.html").length, 1);
  assert.equal(t.writes().length, 1);
  assert.doesNotMatch(t.app.$("message").textContent, /[Rr]eload/);
});

// ---------- pending save ----------

const twoPages = { pageExtra: { totalPages: 2, hasNext: true } };

test("pending save disables inputs, Save, Cancel and conflicting actions", async () => {
  const t = await setup(twoPages);
  const d = deferred();
  t.server.save = () => d.promise;
  t.edit();
  t.type("Being saved", "text");
  await t.submit();

  for (const id of ["title", "description", "submit-btn", "cancel-btn", "logout-btn", "next-btn", "prev-btn"]) {
    assert.equal(t.app.$(id).disabled, true, `${id} should be disabled`);
  }
  for (const button of t.app.$("notes-list").querySelectorAll("button")) assert.equal(button.disabled, true);

  t.app.$("cancel-btn").click();
  t.edit();
  t.app.$("notes-list").querySelector("button.danger").click();
  await t.submit();
  t.assertDraft("Being saved", "text");
  assert.equal(t.app.$("submit-btn").textContent, "Saving...");
  assert.equal(t.writes().length, 1, "only the first save was sent");

  d.resolve(response(200, {}));
  await settle();
  t.assertDraft("", ""); // cleared only after confirmed success
  assert.equal(t.app.$("title").disabled, false);
  assert.equal(t.app.$("description").disabled, false);
});

test("failed save restores the right enabled/disabled state and preserves content", async () => {
  const t = await setup(twoPages);
  const d = deferred();
  t.server.save = () => d.promise;
  t.edit();
  t.type("Not lost", "still here");
  await t.submit();
  d.resolve(response(500, {}));
  await settle();

  t.assertDraft("Not lost", "still here");
  for (const id of ["title", "description", "submit-btn", "cancel-btn", "logout-btn", "next-btn"]) {
    assert.equal(t.app.$(id).disabled, false, `${id} should be enabled again`);
  }
  assert.equal(t.app.$("prev-btn").disabled, true, "there is no previous page, so it stays disabled");
  for (const button of t.app.$("notes-list").querySelectorAll("button")) assert.equal(button.disabled, false);
  assert.equal(t.app.$("submit-btn").textContent, "Update Note");
  assert.equal(t.app.hidden("cancel-btn"), false);
});

test("a list that finishes loading during a pending save renders disabled buttons", async () => {
  const list = deferred();
  const save = deferred();
  const app = await open("index.html", ["common.js", "script.js"], (c) => {
    if (c.url === "/api/auth/me") return response(200, { username: "demo" });
    return c.method === "GET" ? list.promise : save.promise;
  });
  app.$("title").value = "x";
  app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  list.resolve(response(200, page([NOTE])));
  await settle();
  for (const button of app.$("notes-list").querySelectorAll("button")) assert.equal(button.disabled, true);
});
