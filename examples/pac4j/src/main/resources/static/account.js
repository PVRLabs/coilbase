const account = document.querySelector("#account");
const message = document.querySelector("#message");
const identity = document.querySelector("#identity");
const list = document.querySelector("#tasks");
const rowTemplate = document.querySelector("#task-row");
const form = document.querySelector("#add-task");
const title = document.querySelector("#title");
const logout = document.querySelector("#logout");
let csrfToken;
let busy = false;

async function loadAccount() {
  const response = await fetch("/account");
  if (response.status === 401) {
    window.location.replace("/");
    return;
  }
  if (!response.ok) throw new Error("Unable to load your account.");

  const data = await response.json();
  csrfToken = data.csrfToken;
  identity.textContent = `Signed in as ${data.username}`;
  list.replaceChildren();
  for (const task of data.tasks) {
    const row = rowTemplate.content.cloneNode(true);
    row.querySelector("span").textContent = task.completed ? `${task.title} (complete)` : task.title;
    const complete = row.querySelector("button");
    complete.hidden = task.completed;
    complete.addEventListener("click", () => change(async () => {
      if (await post(`/tasks/${task.id}/complete`)) await loadAccount();
    }));
    list.append(row);
  }
  document.querySelector("#empty").hidden = data.tasks.length !== 0;
  account.hidden = false;
  logout.hidden = false;
}

async function post(path, task) {
  const headers = { pac4jCsrfToken: csrfToken };
  if (task) headers["Content-Type"] = "application/json";
  const response = await fetch(path, { method: "POST", headers, body: JSON.stringify(task) });
  if (response.status === 401) {
    window.location.replace("/");
    return false;
  }
  if (response.status === 403) {
    await loadAccount();
    throw new Error("This form expired. Please try again.");
  }
  if (!response.ok) throw new Error("Unable to make that change.");
  return true;
}

async function change(action) {
  // Keep each write and its account refresh together, including logout.
  if (busy) return;
  busy = true;
  account.inert = true;
  logout.disabled = true;
  message.textContent = "";
  try {
    await action();
  } catch (error) {
    message.textContent = error.message || "Unable to reach the task tracker.";
  } finally {
    account.inert = false;
    logout.disabled = false;
    busy = false;
  }
}

form.addEventListener("submit", event => {
  event.preventDefault();
  change(async () => {
    if (await post("/tasks", { title: title.value })) {
      form.reset();
      await loadAccount();
    }
  });
});

logout.addEventListener("click", () => change(async () => {
  if (await post("/logout")) window.location.replace("/");
}));

window.addEventListener("pageshow", () => change(async () => {
  // Recheck the server session even if the browser restored the page from history.
  account.hidden = true;
  logout.hidden = true;
  identity.textContent = "";
  await loadAccount();
}));
