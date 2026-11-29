import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import { api } from '../../services';

export type Session = {
  accessToken: string; refreshToken: string; userId: string; tenantId: string;
  tenantName: string; firstName: string; lastName?: string; roles: string[]; permissions: string[];
};
type AuthState = {
  session: Session | null; loading: boolean;
  login: (tenantSlug: string, email: string, password: string) => Promise<Session>;
  logout: () => Promise<void>;
};
export const useAuth = create<AuthState>()(persist((set, get) => ({
  session: null, loading: false,
  login: async (tenantSlug, email, password) => {
    if (get().loading) throw new Error('Login already in progress');
    set({ loading: true });
    try {
      const response = await api.post('/auth/login', { tenantSlug: tenantSlug.trim(), email: email.trim(), password });
      const session = response.data.data as Session;
      if (!session?.accessToken || !session?.refreshToken) throw new Error('Invalid login response from server');
      localStorage.setItem('projexa_access_token', session.accessToken);
      localStorage.setItem('projexa_refresh_token', session.refreshToken);
      set({ session });
      return session;
    } finally {
      set({ loading: false });
    }
  },
  logout: async () => {
    const token = localStorage.getItem('projexa_refresh_token');
    try { if (token) await api.post('/auth/logout', { refreshToken: token }); }
    finally {
      localStorage.removeItem('projexa_access_token');
      localStorage.removeItem('projexa_refresh_token');
      set({ session: null });
    }
  },
}), {
  name: 'projexa-auth',
  version: 2,
  partialize: state => ({ session: state.session }),
  merge: (persistedState, currentState) => ({
    ...currentState,
    ...(persistedState as Partial<AuthState>),
    // Never restore an in-flight UI state across a page reload.
    loading: false,
  }),
}));
