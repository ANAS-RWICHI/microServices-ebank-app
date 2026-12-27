import { Routes } from '@angular/router';
import { Accounts } from './account/account';
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'credits' },
  {path:"account",component:Accounts},
  {
    path: 'credits',
    loadComponent: () => import('./credit/credits').then(module => module.Credits),
  },
];
