import { Routes } from '@angular/router';

export const errorRoute: Routes = [
  {
    path: 'error',
    loadComponent: () => import('./error.component'),
    title: 'Something Went Wrong',
  },
  {
    path: 'accessdenied',
    loadComponent: () => import('./error.component'),
    data: {
      errorMessage: 'You are not authorized to access this page.',
    },
    title: 'Access Denied',
  },
  {
    path: '404',
    loadComponent: () => import('./error.component'),
    data: {
      errorMessage: 'The page does not exist.',
    },
    title: 'Page Not Found',
  },
  {
    path: '**',
    redirectTo: '/404',
  },
];
