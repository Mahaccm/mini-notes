const test = require("node:test");
const assert = require("node:assert");
const { open, response, settle, deferred } = require("./harness");

const openLogin = (handler, url) => open("login.html", ["common.js", "login.js"], handler, { url });
async function submit(app, user = "demo", pass = "pw") {
  app.$("username").value = user;
  app.$("password").value = pass;
  app.$("login-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  await settle();
}

test("expired-session notice is shown on login page", async () => {
  const app = await openLogin(() => response(200, {}), "http://localhost/login.html?expired=1");
  assert.match(app.$("login-message").textContent, /session has expired/);
});

test("wrong password shows an error, clears the password and re-enables the button", async () => {
  const app = await openLogin(() => response(401, { message: "Incorrect username or password" }));
  await submit(app);
  assert.match(app.$("login-message").textContent, /Incorrect username or password/);
  assert.equal(app.$("password").value, "");
  assert.equal(app.$("login-btn").disabled, false);
  assert.deepEqual(app.navigations, []);
});

test("network error on login shows a clear message", async () => {
  const app = await openLogin(() => { throw new TypeError("Failed to fetch"); });
  await submit(app);
  assert.match(app.$("login-message").textContent, /Could not reach the server/);
  assert.equal(app.$("login-btn").disabled, false);
});

test("server error on login is not reported as success", async () => {
  const app = await openLogin(() => response(500, {}));
  await submit(app);
  assert.match(app.$("login-message").textContent, /went wrong on the server/);
  assert.deepEqual(app.navigations, []);
});

test("rapid repeated login clicks send one request; button disabled while pending", async () => {
  const d = deferred();
  const app = await openLogin(() => d.promise);
  app.$("username").value = "demo";
  app.$("password").value = "pw";
  for (let i = 0; i < 3; i++) app.$("login-form").dispatchEvent(new app.w.Event("submit", { cancelable: true }));
  await settle();
  assert.equal(app.calls.length, 1);
  assert.equal(app.$("login-btn").disabled, true);
  d.resolve(response(401, {}));
  await settle();
  assert.equal(app.$("login-btn").disabled, false);
});

test("successful login sends CSRF token and goes to the notes page; password is not logged", async () => {
  const app = await openLogin(() => response(200, { message: "Logged in" }));
  await submit(app, "demo", "super-secret-pw");
  assert.equal(app.calls[0].headers["X-XSRF-TOKEN"], "test-token-123");
  assert.deepEqual(app.navigations, ["/"]);
  assert.deepEqual(app.logs, []);
});
