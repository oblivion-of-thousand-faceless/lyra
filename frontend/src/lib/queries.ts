import { QueryClient } from '@tanstack/react-query';

export const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: 1, staleTime: 15_000, refetchOnWindowFocus: true },
  },
});

export const keys = {
  today: ['today'] as const,
  feed: ['feed'] as const,
  tasks: ['tasks'] as const,
  prep: (id: number) => ['prep', String(id)] as const,
  clients: (p?: object) => ['clients', p ?? {}] as const,
  client: (id: number | string) => ['client', String(id)] as const,
  tags: ['client-tags'] as const,
  notes: (p?: object) => ['notes', p ?? {}] as const,
  sessions: (clientId: number) => ['sessions', clientId] as const,
  session: (id: number | string) => ['session', String(id)] as const,
  sessionContext: (id: number | string) => ['session-context', String(id)] as const,
  homework: (clientId: number) => ['homework', clientId] as const,
  goals: (clientId: number) => ['goals', clientId] as const,
  measures: (clientId: number) => ['measures', clientId] as const,
  instruments: ['instruments'] as const,
  checkins: (clientId: number) => ['checkins', clientId] as const,
  habits: (clientId: number) => ['habits', clientId] as const,
  journal: (clientId: number) => ['journal', clientId] as const,
  safety: (clientId: number) => ['safety', clientId] as const,
  documents: (clientId: number) => ['documents', clientId] as const,
  payments: (clientId: number) => ['payments', clientId] as const,
  appointments: (from: string, to: string, clientId?: number) => ['appointments', from, to, clientId ?? 0] as const,
  access: (clientId: number) => ['access', clientId] as const,
  consents: (clientId: number) => ['consents', clientId] as const,
  intake: (clientId: number) => ['intake', clientId] as const,
  audit: (clientId: number) => ['audit', clientId] as const,
  settings: ['settings'] as const,
  billing: (month?: string) => ['billing', month ?? ''] as const,
  methods: ['methods'] as const,
  method: (id: number) => ['method', id] as const,
  clientMethods: (clientId: number) => ['client-methods', clientId] as const,
  clientApps: (clientId: number) => ['client-apps', clientId] as const,
  inbox: ['inbox'] as const,
  messages: (clientId: number) => ['messages', clientId] as const,
};
