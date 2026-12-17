// Shared helper for talking to the backend. Used by index.html (script.js) and login.html (login.js).
// - Sends the CSRF token (from the XSRF-TOKEN cookie) on every request that changes data.
// - Turns every failure into an ApiError with a clear `kind`, so the pages can show helpful messages.
// - Never retries automatically (a repeated POST could create a duplicate note).
// - Never logs request or response contents.
(function () {
  class ApiError extends Error {
    // kind: "network" | "unauthorized" | "forbidden" | "notfound" | "invalid" | "server"
    constructor(kind, status, message, fieldErrors) {
      super(message);
      this.kind = kind;
      this.status = status;
      this.fieldErrors = fieldErrors || {};
    }
  }

  function csrfToken() {
    const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
    return match ? decodeURIComponent(match[1]) : "";
  }

  async function readJson(response) {
    try {
      return await response.json();
    } catch (e) {
      return null; // empty body (204) or not JSON
    }
  }

  // options.json: object sent as JSON; options.form: object sent as form fields (login);
  // options.formData: a FormData (file upload)
  async function request(method, url, options) {
    const opts = options || {};
    const headers = { Accept: "application/json" };
    let body;
    if (opts.json !== undefined) {
      headers["Content-Type"] = "application/json";
      body = JSON.stringify(opts.json);
    } else if (opts.form) {
      body = new URLSearchParams(opts.form);
    } else if (opts.formData) {
      body = opts.formData; // file upload: the browser sets the multipart Content-Type itself
    }
    if (method !== "GET") {
      headers["X-XSRF-TOKEN"] = csrfToken();
    }

    let response;
    try {
      response = await fetch(url, { method, headers, body, credentials: "same-origin" });
    } catch (e) {
      throw new ApiError("network", 0,
        "Could not reach the server. Check your connection and try again.");
    }

    const data = await readJson(response);
    if (response.ok) return data;

    const serverMessage = data && typeof data.message === "string" ? data.message : "";
    if (response.status === 401) {
      throw new ApiError("unauthorized", 401, serverMessage || "Please log in.");
    }
    if (response.status === 403) {
      throw new ApiError("forbidden", 403,
        "The request was rejected for security reasons. Reload the page and try again.");
    }
    if (response.status === 404) {
      throw new ApiError("notfound", 404, serverMessage || "Not found.");
    }
    if (response.status >= 400 && response.status < 500) {
      throw new ApiError("invalid", response.status, serverMessage || "The request was not accepted.",
        data && data.fieldErrors);
    }
    throw new ApiError("server", response.status,
      "Something went wrong on the server. Please try again.");
  }

  window.Api = {
    ApiError,
    // Any page request makes the server (re)issue the XSRF-TOKEN cookie if it is missing.
    // /login.html is public, so this works with or without a session.
    refreshCsrf: () => request("GET", "/login.html"),
    get: (url) => request("GET", url),
    post: (url, options) => request("POST", url, options),
    put: (url, options) => request("PUT", url, options),
    delete: (url) => request("DELETE", url),
  };
})();
