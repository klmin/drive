import '@/app/polyfills';
import '@/app/styles/globals.css';
import { createRoot } from 'react-dom/client';
import { RouterProvider } from 'react-router/dom';
import { router } from '@/app/routing/router';

createRoot(document.getElementById('root')!).render(<RouterProvider router={router} />);
