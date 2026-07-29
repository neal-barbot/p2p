import "@mariozechner/pi-web-ui/app.css";
import {
  AppStorage,
  CustomProvidersStore,
  IndexedDBStorageBackend,
  ProviderKeysStore,
  SessionsStore,
  SettingsStore,
  setAppStorage,
} from "@mariozechner/pi-web-ui";
import "./styles.css";
import "./pin2pin-workbench";

const settings = new SettingsStore();
const providerKeys = new ProviderKeysStore();
const sessions = new SessionsStore();
const customProviders = new CustomProvidersStore();
const storageBackend = new IndexedDBStorageBackend({
  dbName: "pin2pin-workspace",
  version: 1,
  stores: [
    settings.getConfig(),
    providerKeys.getConfig(),
    sessions.getConfig(),
    SessionsStore.getMetadataConfig(),
    customProviders.getConfig(),
  ],
});
settings.setBackend(storageBackend);
providerKeys.setBackend(storageBackend);
sessions.setBackend(storageBackend);
customProviders.setBackend(storageBackend);
setAppStorage(new AppStorage(settings, providerKeys, sessions, customProviders, storageBackend));

const workbench = document.querySelector("pin2pin-workbench");
if (workbench) {
  const params = new URLSearchParams(window.location.search);
  const workspaceId = params.get("workspaceId") ?? document.body.dataset.workspaceId ?? "";
  workbench.setAttribute("workspace-id", workspaceId);
  const username = document.body.dataset.username ?? "";
  const nickname = document.body.dataset.nickname ?? "";
  if (username) {
    workbench.setAttribute("username", username);
  }
  if (nickname) {
    workbench.setAttribute("nickname", nickname);
  }
}
