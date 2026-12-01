import axios from "axios";
import { token, url as baseUrl } from "../../../api";

const http = axios.create({
  baseURL: `${baseUrl}dqr/ahd`,
  headers: { Authorization: `Bearer ${token}` },
});

const clean = (params) => {
  const out = {};
  Object.keys(params || {}).forEach((key) => {
    if (params[key] !== undefined && params[key] !== null && params[key] !== "") out[key] = params[key];
  });
  return out;
};

// type is "actions" or "findings"
const ahdApi = {
  permissions: () => http.get("/permissions").then((r) => r.data),
  overview: (params) => http.get("/overview", { params: clean(params) }).then((r) => r.data),
  refresh: () => http.post("/refresh").then((r) => r.data),
  refreshStatus: () => http.get("/refresh/status").then((r) => r.data),
  rules: () => http.get("/rules").then((r) => r.data),
  clients: (params) => http.get("/clients", { params: clean(params) }).then((r) => r.data),
  client: (personUuid) => http.get(`/clients/${personUuid}`).then((r) => r.data),
  items: (params) => http.get("/items", { params: clean(params) }).then((r) => r.data),
  item: (type, id) => http.get(`/${type}/${id}`).then((r) => r.data),
  itemAction: (type, id, action, body = {}) => http.post(`/${type}/${id}/${action}`, body).then((r) => r.data),
  users: () => http.get("/users").then((r) => r.data),
  assignees: () => http.get("/assignees").then((r) => r.data),
  report: (params) => http.get("/reports/summary", { params: clean(params) }).then((r) => r.data),
  exportReport: (params) => http.get("/reports/export", { params: clean(params), responseType: "blob" }).then((r) => r.data),
};

export { errorMessage } from "../Cbs/cbsApi";
export default ahdApi;
