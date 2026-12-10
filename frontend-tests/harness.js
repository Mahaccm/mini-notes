// Loads the real index.html / login.html + scripts into jsdom with a fake backend (fetch).
const fs = require("node:fs");
const path = require("node:path");
const { JSDOM, VirtualConsole } = require("jsdom");

const STATIC = path.join(__dirname, "..", "src", "main", "resources", "static");
const read = (f) => fs.readFileSync(path.join(STATIC, f), "utf8");

function response(status, body) {
  return { ok: status >= 200 && status < 300, status, json: async () => { if (body === undefined) throw new Error("no body"); return body; } };
}
const page = (items, extra = {}) => ({
  items, page: 0, size: 20, totalItems: items.length, totalPages: 1, hasPrevious: false, hasNext: false, ...extra,
});
const tick = (ms = 0) => new Promise((r) => setTimeout(r, ms));
async function settle() { for (let i = 0; i < 5; i++) await tick(0); }
function deferred() { let resolve, reject; const promise = new Promise((a, b) => { resolve = a; reject = b; }); return { promise, resolve, reject }; }

// handler(call) -> response object | Promise | throws (network error)
async function open(htmlFile, scripts, handler, { url = "http://localhost/" } = {}) {
  const logs = [];
  const vc = new VirtualConsole();
  vc.on("log", (...a) => logs.push(a.join(" ")));
  const dom = new JSDOM(read(htmlFile).replace(/<script[^>]*><\/script>/g, ""), {
    url, runScripts: "outside-only", virtualConsole: vc,
  });
  const w = dom.window;
  const calls = [];
  const navigations = [];
  // jsdom has no modal dialogs: minimal stand-in (the real <dialog> is the browser's job)
  const proto = w.HTMLDialogElement.prototype;
  proto.showModal = function () { this.setAttribute("open", ""); };
  proto.close = function () {
    if (!this.hasAttribute("open")) return;
    this.removeAttribute("open");
    this.dispatchEvent(new w.Event("close"));
  };
  w.fetch = (u, opts = {}) => {
    const call = { url: u, method: opts.method || "GET", headers: opts.headers || {}, body: opts.body };
    calls.push(call);
    try { return Promise.resolve(handler(call, w)); } catch (e) { return Promise.reject(e); }
  };
  w.confirm = () => true;
  w.scrollTo = () => {};
  w.__navigate = (u) => navigations.push(u);
  w.document.cookie = "XSRF-TOKEN=test-token-123; path=/";
  for (const s of scripts) {
    // jsdom cannot navigate; route navigation through a spy
    w.eval(read(s).replaceAll("window.location.assign(", "window.__navigate("));
  }
  await settle();
  const $ = (id) => w.document.getElementById(id);
  return { w, $, calls, navigations, logs, hidden: (id) => $(id).classList.contains("hidden") };
}

module.exports = { open, response, page, settle, tick, deferred };
