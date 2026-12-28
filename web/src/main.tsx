import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider, Navigate } from 'react-router-dom';
import { lazy, Suspense, useEffect, useState } from 'react';
import axios from 'axios';
import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query';
import './index.css';

import AppShell from './components/AppShell';
import LoginPage from './pages/LoginPage';
import DashboardPage from './pages/DashboardPage';
import UsersPage from './pages/UsersPage';
import RestaurantsPage from './pages/RestaurantsPage';
import OrdersPage from './pages/OrdersPage';
import SystemParamsPage from './pages/SystemParamsPage';
import { LoadingCenter } from './components/ui';
import NotificationsPage from './pages/NotificationsPage';
import CategoriesPage from './pages/CategoriesPage';
import MenuItemsPage from './pages/MenuItemsPage';
import DeliveryOrdersPage from './pages/DeliveryOrdersPage';
import AuditLogsPage from './pages/AuditLogsPage';
import WalletsPage from './pages/WalletsPage';

const ReportsPage = lazy(() => import('./pages/ReportsPage'));

function reportError(error: Error) {
  const body = axios.isAxiosError(error) ? error.response?.data : null;
  const message = [body?.message || error.message, ...Object.values(body?.details ?? {})].join(' · ');
  window.dispatchEvent(new CustomEvent('operation-error', { detail: message }));
}

function OperationAlert() {
  const [message, show] = useState('');
  useEffect(() => {
    const handler = (event: Event) => show((event as CustomEvent<string>).detail);
    window.addEventListener('operation-error', handler);
    return () => window.removeEventListener('operation-error', handler);
  }, []);
  return message ? <div role="alert" className="operation-alert">
    {message} <button className="btn btn-ghost btn-sm" onClick={() => show('')}>Dismiss</button>
  </div> : null;
}

const queryClient = new QueryClient({
  queryCache: new QueryCache({ onError: reportError }),
  mutationCache: new MutationCache({ onError: reportError }),
  defaultOptions: {
    queries: {
      retry: false,
      refetchOnWindowFocus: true,
      staleTime: 0,
    },
  },
});

const router = createBrowserRouter([
  { path: '/login', element: <LoginPage /> },
  {
    path: '/',
    element: <AppShell />,
    children: [
      { index: true, element: <DashboardPage /> },
      { path: 'users', element: <UsersPage /> },
      { path: 'restaurants', element: <RestaurantsPage /> },
      { path: 'orders', element: <OrdersPage /> },
      { path: 'system-params', element: <SystemParamsPage /> },
      { path: 'reports', element: <Suspense fallback={<LoadingCenter />}><ReportsPage /></Suspense> },
      { path: 'notifications', element: <NotificationsPage /> },
      { path: 'categories', element: <CategoriesPage /> },
      { path: 'menu-items', element: <MenuItemsPage /> },
      { path: 'delivery-orders', element: <DeliveryOrdersPage /> },
      { path: 'audit-logs', element: <AuditLogsPage /> },
      { path: 'wallets', element: <WalletsPage /> },
      { path: '*', element: <Navigate to="/" replace /> },
    ],
  },
]);

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <OperationAlert />
      <RouterProvider router={router} />
    </QueryClientProvider>
  </StrictMode>
);
