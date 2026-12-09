const loginForm = document.getElementById("login-form");
const usernameInput = document.getElementById("username");
const passwordInput = document.getElementById("password");
const loginBtn = document.getElementById("login-btn");
const loginMessage = document.getElementById("login-message");

let loginPending = false;

function showLoginMessage(text) {
  loginMessage.textContent = text;
  loginMessage.classList.remove("hidden");
}

if (new URLSearchParams(window.location.search).get("expired")) {
  showLoginMessage("Your session has expired. Please sign in again.");
}

loginForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (loginPending) return; // ignore rapid repeated clicks
  loginPending = true;
  loginBtn.disabled = true;
  loginBtn.textContent = "Signing in...";
  loginMessage.classList.add("hidden");

  try {
    await Api.post("/api/auth/login", {
      form: { username: usernameInput.value.trim(), password: passwordInput.value },
    });
    window.location.assign("/");
    return; // keep the button disabled while navigating
  } catch (error) {
    if (error.kind === "unauthorized") {
      showLoginMessage("Incorrect username or password.");
    } else {
      showLoginMessage(error.message);
    }
    passwordInput.value = "";
  }
  loginPending = false;
  loginBtn.disabled = false;
  loginBtn.textContent = "Sign in";
});
