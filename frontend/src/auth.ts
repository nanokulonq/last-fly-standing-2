import { create } from 'zustand';

export type User = { id: number; username: string | null; role: 'user' | 'admin' };
type Auth = { user: User | null; csrfToken: string | null; loginAvailable: boolean; localLoginAvailable: boolean; status: 'loading' | 'ready' | 'error'; error: string };
export const useAuth = create<Auth>(() => ({ user: null, csrfToken: null, loginAvailable: false, localLoginAvailable: false, status: 'loading', error: '' }));

export async function request(path: string, method = 'GET', body?: object, signal?: AbortSignal) {
  const response = await fetch(path, {
    method, credentials: 'same-origin', cache: 'no-store', signal,
    headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...(method !== 'GET' ? { 'X-CSRF-Token': useAuth.getState().csrfToken ?? '' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (response.status === 204) return null;
  const value = await response.json();
  if (!response.ok) {
    if (response.status === 401) useAuth.setState({ user: null, csrfToken: null });
    throw new Error(value.error || 'Could not load your profile. Please try again.');
  }
  return value;
}
export async function refreshAuth(): Promise<User | null> {
  try {
    const value = await request('/api/auth/me');
    useAuth.setState({ ...value, status: 'ready' });
    return value.user;
  } catch {
    useAuth.setState({ status: 'error', error: 'Could not load your profile. Please try again.' });
    throw new Error('Could not load your profile. Please try again.');
  }
}
export async function loadAuth() {
  const url = new URL(location.href);
  if (url.searchParams.has('authError')) {
    useAuth.setState({ error: 'Telegram login failed. Please try again.' });
    url.searchParams.delete('authError'); history.replaceState(null, '', url.pathname + url.search);
  }
  await refreshAuth().catch(() => {});
}
export async function chooseUsername(username: string) {
  const value = await request('/api/profile', 'PUT', { username });
  useAuth.setState({ user: value.user, error: '' });
}
export async function loginLocal() {
  const value = await request('/api/auth/local', 'POST');
  useAuth.setState({ ...value, error: '' });
}
export async function logout() {
  await request('/api/auth/logout', 'POST');
  useAuth.setState({ user: null, csrfToken: null, error: '' });
}
