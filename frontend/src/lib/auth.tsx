// Sign-in state: the therapist profile or null. A single /me request on startup; a 401 anywhere → sign out.
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, onUnauthorized } from './api';
import type { Me } from './types';

interface Ctx { me: Me | null; loading: boolean; setMe: (m: Me | null) => void; refresh: () => Promise<void> }
const AuthContext = createContext<Ctx>({ me: null, loading: true, setMe: () => {}, refresh: async () => {} });

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  const [loading, setLoading] = useState(true);
  const refresh = useCallback(async () => {
    try { setMe(await api.me()); } catch { setMe(null); } finally { setLoading(false); }
  }, []);
  useEffect(() => { refresh(); }, [refresh]);
  useEffect(() => onUnauthorized(() => setMe(null)), []);
  const value = useMemo(() => ({ me, loading, setMe, refresh }), [me, loading, refresh]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export const useAuth = () => useContext(AuthContext);
