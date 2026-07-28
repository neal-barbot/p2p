import "@mariozechner/pi-web-ui/app.css";
import "./styles.css";
import "./pin2pin-workbench";

const workbench = document.querySelector("pin2pin-workbench");
if (workbench) {
  const params = new URLSearchParams(window.location.search);
  const workspaceId = params.get("workspaceId") ?? document.body.dataset.workspaceId ?? "";
  workbench.setAttribute("workspace-id", workspaceId);
}
