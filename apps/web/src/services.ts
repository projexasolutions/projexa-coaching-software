import axios from 'axios';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api/v1';

export const api = axios.create({
  baseURL: API_BASE_URL,
  timeout: 15000,
});

api.interceptors.request.use(config => {
  const token = localStorage.getItem('projexa_access_token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

api.interceptors.response.use(response => response, async error => {
  const original = error.config;
  const isAuthEndpoint = /\/auth\/(login|refresh|logout)$/.test(original?.url ?? '');
  if (error.response?.status === 401 && !isAuthEndpoint && !original?._refreshAttempted && localStorage.getItem('projexa_refresh_token')) {
    original._refreshAttempted = true;
    try {
      const refresh = await axios.post(`${API_BASE_URL}/auth/refresh`, {
        refreshToken: localStorage.getItem('projexa_refresh_token'),
      }, { timeout: 15000 });
      const data = refresh.data.data;
      localStorage.setItem('projexa_access_token', data.accessToken);
      localStorage.setItem('projexa_refresh_token', data.refreshToken);
      original.headers.Authorization = `Bearer ${data.accessToken}`;
      return api.request(original);
    } catch {
      localStorage.removeItem('projexa_access_token');
      localStorage.removeItem('projexa_refresh_token');
      window.location.href = '/login';
    }
  }
  return Promise.reject(error);
});
