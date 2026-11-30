import { Routes } from '@angular/router';

const routes: Routes = [
  {
    path: 'authority',
    title: 'Access Roles',
    loadChildren: () => import('./admin/authority/authority.routes'),
  },
  {
    path: 'event',
    title: 'Events',
    loadChildren: () => import('./event/event.routes'),
  },
  {
    path: 'group',
    title: 'Communities',
    loadChildren: () => import('./group/group.routes'),
  },
  /* jhipster-needle-add-entity-route - JHipster will add entity modules routes here */
];

export default routes;
