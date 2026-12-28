import { api } from './client';

export interface LoginResponse {
  data: { accessToken: string; refreshToken: string; username?: string; role?: string };
}

export const login = (usernameOrEmail: string, password: string) =>
  api.post<LoginResponse>('/auth/login', { usernameOrEmail, password });

export const getProfile = (accessToken: string) =>
  api.get<{ data: { username: string; role: string; status: string } }>('/me', {
    headers: { Authorization: `Bearer ${accessToken}` },
  });

export const logout = (refreshToken: string, accessToken?: string) =>
  api.post('/auth/logout', { refreshToken }, accessToken
    ? { headers: { Authorization: `Bearer ${accessToken}` } }
    : undefined);
