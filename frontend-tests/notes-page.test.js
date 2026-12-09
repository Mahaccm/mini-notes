const test = require("node:test");
const assert = require("node:assert");
const { open, response, page, settle, deferred } = require("./harness");

const notesPage = (...titles) => page(titles.map((t, i) => ({ id: i + 1, title: t, description: "d" + i })));
const openNotes = (handler) => open("index.html", ["common.js", "script.js"], handler);
const me = (c) => c.url.startsWith("/api/auth/me") ? response(200, { username: "demo" }) : null;

async function fill(app, title, description = "") {
  app.$("title").value = title;
  app.$("description").value = description;
}
const submit = async (app) => { app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true })); await settle(); };

test("shows a loading state, then notes", async () => {
  const d = deferred();
  const app = await openNotes((c) => me(c) || (c.url.startsWith("/api/notes") ? d.promise : null));
  assert.equal(app.hidden("loading-message"), false);
  d.resolve(response(200, notesPage("One", "Two")));
  await settle();
  assert.equal(app.hidden("loading-message"), true);
  assert.equal(app.$("notes-list").querySelectorAll(".note").length, 2);
});

test("shows an empty state", async () => {
  const app = await openNotes((c) => me(c) || response(200, page([])));
  assert.equal(app.hidden("empty-message"), false);
});

test("network error on list shows an error with retry, and retry works", async () => {
  let fail = true;
  const app = await openNotes((c) => {
    if (c.url.startsWith("/api/auth/me")) return response(200, { username: "demo" });
    if (fail) throw new TypeError("Failed to fetch");
    return response(200, notesPage("Recovered"));
  });
  assert.equal(app.hidden("error-box"), false);
  assert.match(app.$("error-text").textContent, /Could not reach the server/);
  assert.equal(app.hidden("empty-message"), true, "must not claim 'no notes' when the load failed");
  fail = false;
  app.$("retry-btn").click();
  await settle();
  assert.equal(app.hidden("error-box"), true);
  assert.equal(app.$("notes-list").textContent.includes("Recovered"), true);
});

test("HTTP 500 on list shows a generic error", async () => {
  const app = await openNotes((c) => me(c) || response(500, { message: "org.postgresql.util.PSQLException secret" }));
  assert.equal(app.hidden("error-box"), false);
  assert.doesNotMatch(app.$("error-text").textContent, /PSQL|secret/);
});

test("expired session (401) sends the user to the login page", async () => {
  const app = await openNotes(() => response(401, { message: "Please log in" }));
  assert.deepEqual(app.navigations, ["/login.html?expired=1"]);
});

test("failed save keeps the typed text, shows the error, and never shows success", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? response(500, {}) : response(200, page([]))));
  await fill(app, "My title", "My long description");
  await submit(app);
  assert.equal(app.$("title").value, "My title");
  assert.equal(app.$("description").value, "My long description");
  assert.match(app.$("message").textContent, /Not saved/);
  assert.equal(app.$("message").classList.contains("error"), true);
  assert.doesNotMatch(app.$("message").textContent, /Note added/);
  assert.equal(app.$("submit-btn").disabled, false, "button restored after failure");
  assert.equal(app.$("submit-btn").textContent, "Add Note");
});

test("network failure on save keeps the form and does not retry the POST", async () => {
  const app = await openNotes((c) => {
    if (c.method === "POST") throw new TypeError("Failed to fetch");
    return me(c) || response(200, page([]));
  });
  await fill(app, "Keep me");
  await submit(app);
  assert.equal(app.$("title").value, "Keep me");
  assert.match(app.$("message").textContent, /Could not reach the server/);
  assert.equal(app.calls.filter((c) => c.method === "POST").length, 1);
});

test("server validation error is shown and the form is kept", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST"
    ? response(400, { message: "Title must be at most 200 characters" }) : response(200, page([]))));
  await fill(app, "x");
  await submit(app);
  assert.match(app.$("message").textContent, /Title must be at most 200 characters/);
  assert.equal(app.$("title").value, "x");
});

test("successful save clears the form, goes to page 1 and reloads", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? response(201, { id: 9 }) : response(200, page([]))));
  await fill(app, "New");
  await submit(app);
  assert.equal(app.$("title").value, "");
  assert.match(app.$("message").textContent, /Note added/);
  assert.equal(app.calls.filter((c) => c.method === "GET" && c.url.startsWith("/api/notes")).length, 2);
});

test("client enforces title and description limits before sending", async () => {
  const app = await openNotes((c) => me(c) || response(200, page([])));
  assert.equal(app.$("title").maxLength, 200);
  assert.equal(app.$("description").maxLength, 10000);
  await fill(app, "a".repeat(201));
  await submit(app);
  assert.equal(app.calls.filter((c) => c.method === "POST").length, 0);
  await fill(app, "   ");
  await submit(app);
  assert.equal(app.calls.filter((c) => c.method === "POST").length, 0);
});

test("rapid repeated submits send only one request while pending; button is disabled then restored", async () => {
  const d = deferred();
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? d.promise : response(200, page([]))));
  await fill(app, "Once");
  app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  app.$("note-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  await settle();
  assert.equal(app.calls.filter((c) => c.method === "POST").length, 1);
  assert.equal(app.$("submit-btn").disabled, true);
  d.resolve(response(500, {}));
  await settle();
  assert.equal(app.$("submit-btn").disabled, false);
});

test("sends the CSRF token on writes but not on reads", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? response(201, {}) : response(200, page([]))));
  await fill(app, "T");
  await submit(app);
  const post = app.calls.find((c) => c.method === "POST");
  assert.equal(post.headers["X-XSRF-TOKEN"], "test-token-123");
  assert.equal(app.calls.find((c) => c.method === "GET").headers["X-XSRF-TOKEN"], undefined);
});

test("failed delete shows an error (not success) and restores the button", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "DELETE" ? response(500, {}) : response(200, notesPage("A"))));
  app.$("notes-list").querySelector("button.danger").click();
  await settle();
  assert.match(app.$("message").textContent, /Not deleted/);
  assert.doesNotMatch(app.$("message").textContent, /Note deleted/);
  assert.equal(app.$("notes-list").querySelector("button.danger").disabled, false);
});

test("delete pending disables buttons and ignores a second click", async () => {
  const d = deferred();
  const app = await openNotes((c) => me(c) || (c.method === "DELETE" ? d.promise : response(200, notesPage("A", "B"))));
  const [del1, del2] = app.$("notes-list").querySelectorAll("button.danger");
  del1.click();
  del1.click();
  del2.click();
  await settle();
  assert.equal(app.calls.filter((c) => c.method === "DELETE").length, 1);
  assert.equal(del1.disabled, true);
  assert.equal(del2.disabled, true);
  d.resolve(response(204));
  await settle();
  assert.match(app.$("message").textContent, /Note deleted/);
});

test("deleting a note that is already gone reports it instead of success", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "DELETE" ? response(404, { message: "Note not found" }) : response(200, notesPage("A"))));
  app.$("notes-list").querySelector("button.danger").click();
  await settle();
  assert.match(app.$("message").textContent, /already deleted/);
  assert.equal(app.$("message").classList.contains("error"), true);
});

test("session expiring during a save redirects to login", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? response(401, {}) : response(200, page([]))));
  await fill(app, "x");
  await submit(app);
  assert.deepEqual(app.navigations, ["/login.html?expired=1"]);
  assert.equal(app.$("title").value, "x");
});

test("note text is rendered as text, never as HTML", async () => {
  const evil = '<img src=x onerror="window.pwned=1"><script>window.pwned=2</script>';
  const app = await openNotes((c) => me(c) || response(200, page([{ id: 1, title: evil, description: evil }])));
  assert.equal(app.$("notes-list").querySelectorAll("img, script").length, 0);
  assert.equal(app.$("notes-list").querySelector("h3").textContent, evil);
  assert.equal(app.w.pwned, undefined);
});

test("pagination: Next/Previous request the right pages and show page numbers", async () => {
  const app = await openNotes((c) => {
    if (c.url.startsWith("/api/auth/me")) return response(200, { username: "demo" });
    const p = Number(new URL(c.url, "http://x").searchParams.get("page"));
    return response(200, page([{ id: 50 - p, title: "p" + p, description: "" }],
      { page: p, totalPages: 3, hasPrevious: p > 0, hasNext: p < 2 }));
  });
  assert.equal(app.hidden("pagination"), false);
  assert.equal(app.$("page-label").textContent, "Page 1 of 3");
  assert.equal(app.$("prev-btn").disabled, true);
  app.$("next-btn").click();
  await settle();
  assert.equal(app.$("page-label").textContent, "Page 2 of 3");
  app.$("prev-btn").click();
  await settle();
  assert.equal(app.$("page-label").textContent, "Page 1 of 3");
});

test("deleting the last note on a page moves back to the previous page", async () => {
  let deleted = false;
  const app = await openNotes((c) => {
    if (c.url.startsWith("/api/auth/me")) return response(200, { username: "demo" });
    if (c.method === "DELETE") { deleted = true; return response(204); }
    const p = Number(new URL(c.url, "http://x").searchParams.get("page"));
    if (p === 0) return response(200, page([{ id: 1, title: "first-page", description: "" }], { totalPages: deleted ? 1 : 2, hasNext: !deleted }));
    return deleted
      ? response(200, page([], { page: p, totalPages: 1, hasPrevious: true }))
      : response(200, page([{ id: 0, title: "only-on-page-2", description: "" }], { page: 1, totalPages: 2, hasPrevious: true }));
  });
  app.$("next-btn").click();
  await settle();
  assert.match(app.$("notes-list").textContent, /only-on-page-2/);
  app.$("notes-list").querySelector("button.danger").click();
  await settle();
  assert.match(app.$("notes-list").textContent, /first-page/);
  assert.equal(app.hidden("error-box"), true);
});

test("logout: failure shows an error and re-enables the button; success goes to login", async () => {
  let ok = false;
  const app = await openNotes((c) => me(c) || (c.url === "/api/auth/logout" ? (ok ? response(200, {}) : response(500, {})) : response(200, page([]))));
  app.$("logout-btn").click();
  await settle();
  assert.match(app.$("message").textContent, /Could not log out/);
  assert.equal(app.$("logout-btn").disabled, false);
  ok = true;
  app.$("logout-btn").click();
  await settle();
  assert.deepEqual(app.navigations, ["/login.html"]);
});

test("nothing is written to console.log (no note or credential dumps)", async () => {
  const app = await openNotes((c) => me(c) || (c.method === "POST" ? response(201, {}) : response(200, notesPage("secret title"))));
  await fill(app, "secret title", "secret text");
  await submit(app);
  assert.deepEqual(app.logs, []);
});
