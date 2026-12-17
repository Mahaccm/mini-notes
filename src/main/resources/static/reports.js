// Patient Reports page. Everything user-supplied is shown with textContent (never as HTML).
// File names and contents are never logged.
const uploadForm = document.getElementById("upload-form");
const clinicInput = document.getElementById("clinic-id");
const patientInput = document.getElementById("patient-id");
const fileInput = document.getElementById("file");
const uploadBtn = document.getElementById("upload-btn");
const messageBox = document.getElementById("message");
const filterForm = document.getElementById("filter-form");
const filterClinic = document.getElementById("filter-clinic");
const reportsList = document.getElementById("reports-list");
const emptyMessage = document.getElementById("empty-message");
const usageBody = document.getElementById("usage-body");
const usageEmpty = document.getElementById("usage-empty");

const MAX_BYTES = 10 * 1024 * 1024;
let activeFilter = "";
let usageSort = "clinicId";
let usageDir = "asc";
let busy = false;

function showMessage(text, isError) {
  messageBox.textContent = text;
  messageBox.classList.toggle("error", Boolean(isError));
  messageBox.classList.remove("hidden");
}

function handleError(error) {
  if (error.kind === "unauthorized") return window.location.assign("/login.html");
  showMessage(error.message || "Something went wrong.", true);
}

function formatSize(bytes) {
  if (bytes < 1024) return bytes + " B";
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + " KB";
  return (bytes / (1024 * 1024)).toFixed(2) + " MB";
}

function renderReport(report) {
  const box = document.createElement("div");
  box.className = "note";
  const title = document.createElement("h3");
  title.textContent = report.fileName;
  const details = document.createElement("p");
  details.textContent = "Clinic " + report.clinicId + " · Patient " + report.patientId + " · "
    + formatSize(report.sizeBytes) + " · " + new Date(report.uploadedAt).toLocaleString();
  const actions = document.createElement("div");
  actions.className = "note-actions";
  const download = document.createElement("a");
  download.href = "/api/reports/" + encodeURIComponent(report.id) + "/download";
  download.textContent = "Download";
  const del = document.createElement("button");
  del.type = "button";
  del.className = "danger";
  del.textContent = "Delete";
  del.addEventListener("click", () => deleteReport(report.id, del));
  actions.append(download, del);
  box.append(title, details, actions);
  return box;
}

async function loadReports() {
  try {
    const url = "/api/reports" + (activeFilter ? "?clinicId=" + encodeURIComponent(activeFilter) : "");
    const items = await Api.get(url);
    reportsList.replaceChildren(...items.map(renderReport));
    emptyMessage.classList.toggle("hidden", items.length > 0);
  } catch (error) {
    handleError(error);
  }
}

async function loadUsage() {
  try {
    const rows = await Api.get("/api/reports/usage?sort=" + usageSort + "&dir=" + usageDir);
    usageBody.replaceChildren(...rows.map((r) => {
      const tr = document.createElement("tr");
      for (const value of [r.clinicId, r.fileCount, r.totalMb.toFixed(2)]) {
        const td = document.createElement("td");
        td.textContent = String(value);
        tr.append(td);
      }
      return tr;
    }));
    usageEmpty.classList.toggle("hidden", rows.length > 0);
    document.querySelectorAll(".sort-btn").forEach((b) => {
      const base = b.textContent.replace(/ [▲▼]$/, "");
      b.textContent = b.dataset.sort === usageSort ? base + (usageDir === "asc" ? " ▲" : " ▼") : base;
    });
  } catch (error) {
    handleError(error);
  }
}

async function deleteReport(id, button) {
  if (busy) return;
  busy = true;
  button.disabled = true;
  try {
    await Api.delete("/api/reports/" + encodeURIComponent(id));
    showMessage("Report deleted.", false);
    await Promise.all([loadReports(), loadUsage()]);
  } catch (error) {
    button.disabled = false;
    handleError(error);
  } finally {
    busy = false;
  }
}

uploadForm.addEventListener("submit", async (event) => {
  event.preventDefault();
  if (busy) return;
  const file = fileInput.files[0];
  if (!file) return showMessage("Please choose a file.", true);
  if (file.size > MAX_BYTES) return showMessage("The file is larger than 10 MB.", true);
  busy = true;
  uploadBtn.disabled = true;
  uploadBtn.textContent = "Uploading...";
  try {
    const data = new FormData();
    data.append("clinicId", clinicInput.value.trim());
    data.append("patientId", patientInput.value.trim());
    data.append("file", file);
    await Api.post("/api/reports", { formData: data });
    showMessage("Report uploaded.", false);
    fileInput.value = "";
    await Promise.all([loadReports(), loadUsage()]);
  } catch (error) {
    handleError(error);
  } finally {
    busy = false;
    uploadBtn.disabled = false;
    uploadBtn.textContent = "Upload report";
  }
});

filterForm.addEventListener("submit", (event) => {
  event.preventDefault();
  activeFilter = filterClinic.value.trim();
  loadReports();
});

document.querySelectorAll(".sort-btn").forEach((b) => b.addEventListener("click", () => {
  if (usageSort === b.dataset.sort) {
    usageDir = usageDir === "asc" ? "desc" : "asc";
  } else {
    usageSort = b.dataset.sort;
    usageDir = "asc";
  }
  loadUsage();
}));

loadReports();
loadUsage();
