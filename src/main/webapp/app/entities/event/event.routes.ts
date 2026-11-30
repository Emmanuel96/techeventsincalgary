import { Routes } from '@angular/router';

import { UserRouteAccessService } from 'app/core/auth/user-route-access.service';
import { ASC } from 'app/config/navigation.constants';
import EventResolve from './route/event-routing-resolve.service';

const eventRoute: Routes = [
  {
    path: '',
    title: 'Events',
    loadComponent: () => import('./list/event.component').then(m => m.EventComponent),
    data: {
      defaultSort: `id,${ASC}`,
    },
    canActivate: [UserRouteAccessService],
  },
  {
    path: ':id/view',
    title: 'Event Details',
    loadComponent: () => import('./detail/event-detail.component').then(m => m.EventDetailComponent),
    resolve: {
      event: EventResolve,
    },
    canActivate: [UserRouteAccessService],
  },
  {
    path: 'new',
    title: 'Add Event',
    loadComponent: () => import('./update/event-update.component').then(m => m.EventUpdateComponent),
    resolve: {
      event: EventResolve,
    },
    canActivate: [UserRouteAccessService],
  },
  {
    path: ':id/edit',
    title: 'Edit Event',
    loadComponent: () => import('./update/event-update.component').then(m => m.EventUpdateComponent),
    resolve: {
      event: EventResolve,
    },
    canActivate: [UserRouteAccessService],
  },
];

export default eventRoute;
