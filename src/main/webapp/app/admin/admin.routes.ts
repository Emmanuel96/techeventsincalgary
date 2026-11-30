import { Routes } from '@angular/router';
/* jhipster-needle-add-admin-module-import - JHipster will add admin modules imports here */

const routes: Routes = [
  {
    path: 'user-management',
    loadChildren: () => import('./user-management/user-management.route'),
    title: 'User Management',
  },
  {
    path: 'docs',
    loadComponent: () => import('./docs/docs.component'),
    title: 'API Documentation',
  },
  {
    path: 'configuration',
    loadComponent: () => import('./configuration/configuration.component'),
    title: 'Application Configuration',
  },
  {
    path: 'health',
    loadComponent: () => import('./health/health.component'),
    title: 'System Health',
  },
  {
    path: 'logs',
    loadComponent: () => import('./logs/logs.component'),
    title: 'Application Logs',
  },
  {
    path: 'metrics',
    loadComponent: () => import('./metrics/metrics.component'),
    title: 'System Metrics',
  },
  /* jhipster-needle-add-admin-route - JHipster will add admin routes here */
];

export default routes;
