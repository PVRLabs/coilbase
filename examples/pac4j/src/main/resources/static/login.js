const form = document.querySelector("#login");
const message = document.querySelector("#message");
const submit = form.querySelector("button");

form.addEventListener("submit", async event => {
  event.preventDefault();
  submit.disabled = true;
  message.textContent = "";
  try {
    // The response sets the anonymous session cookie that the token belongs to.
    const csrf = await fetch("/login/csrf");
    if (!csrf.ok) throw new Error();
    const { csrfToken } = await csrf.json();
    const result = await fetch(form.action, {
      method: "POST",
      headers: { pac4jCsrfToken: csrfToken },
      body: new URLSearchParams(new FormData(form))
    });
    if (result.ok) {
      window.location.replace("/account.html");
    } else {
      message.textContent = result.status === 401
        ? "Username or password is incorrect."
        : "Sign-in failed. Please try again.";
    }
  } catch {
    message.textContent = "Unable to sign in. Please try again.";
  } finally {
    submit.disabled = false;
  }
});
