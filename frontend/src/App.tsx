import { QueryClientProvider } from '@tanstack/react-query';
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { Toaster } from 'sonner';
import { I18nProvider, useT } from './lib/i18n';
import { AuthProvider, useAuth } from './lib/auth';
import { queryClient } from './lib/queries';
import { AppShell } from './components/layout/AppShell';
import { AuthPage } from './pages/Auth';
import { HomePage } from './pages/Home';
import { ClientsPage } from './pages/Clients';
import { ClientPage } from './pages/Client';
import { SessionPage } from './pages/Session';
import { CalendarPage } from './pages/Calendar';
import { SettingsPage } from './pages/Settings';
import { MethodsPage } from './pages/Methods';
import { MethodEditorPage } from './pages/MethodEditor';
import { MessagesPage } from './pages/Messages';

function Guarded() {
  const { me, loading } = useAuth();
  const loc = useLocation();
  if (loading) return <div className="grid min-h-dvh place-items-center text-text-3">…</div>;
  if (!me) return <Navigate to="/login" replace state={{ from: loc.pathname }} />;
  return (
    <AppShell>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route path="/clients" element={<ClientsPage />} />
        <Route path="/clients/:id" element={<ClientPage />} />
        <Route path="/clients/:id/sessions/:sid" element={<SessionPage />} />
        <Route path="/calendar" element={<CalendarPage />} />
        <Route path="/messages" element={<MessagesPage />} />
        <Route path="/messages/:id" element={<MessagesPage />} />
        <Route path="/methods" element={<MethodsPage />} />
        <Route path="/methods/new" element={<MethodEditorPage />} />
        <Route path="/methods/:id/edit" element={<MethodEditorPage />} />
        <Route path="/settings" element={<SettingsPage />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </AppShell>
  );
}

/** Toasts at the bottom; on a phone, above the bottom navigation and the record button (sonner 2: mobileOffset). */
function Toasts() {
  const { t } = useT();
  // sonner labels its region «Notifications alt+T» in English; it was the only untranslated
  // accessible name in a Ukrainian product
  return <Toaster position="bottom-center" richColors closeButton offset={24} mobileOffset={{ bottom: 104 }}
    duration={2500} containerAriaLabel={t('a11y.toasts')} toastOptions={{ className: 'font-sans' }} />;
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <I18nProvider>
        <AuthProvider>
          <BrowserRouter>
            <Routes>
              <Route path="/login" element={<AuthPage mode="login" />} />
              <Route path="/register" element={<AuthPage mode="register" />} />
              <Route path="/forgot" element={<AuthPage mode="forgot" />} />
              <Route path="/reset/:token" element={<AuthPage mode="reset" />} />
              <Route path="/*" element={<Guarded />} />
            </Routes>
          </BrowserRouter>
          <Toasts />
        </AuthProvider>
      </I18nProvider>
    </QueryClientProvider>
  );
}
