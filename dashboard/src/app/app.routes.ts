import { Routes } from '@angular/router';
import { adminGuard } from './auth/admin.guard';
import { authGuard } from './auth/auth.guard';
import { AdminPage } from './pages/admin/admin.page';
import { LoginPage } from './pages/login/login.page';
import { OrderDetailPage } from './pages/order-detail/order-detail.page';
import { OrdersPage } from './pages/orders/orders.page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'orders' },
  { path: 'login', component: LoginPage },
  { path: 'orders', component: OrdersPage, canActivate: [authGuard] },
  { path: 'orders/:id', component: OrderDetailPage, canActivate: [authGuard] },
  { path: 'admin', component: AdminPage, canActivate: [adminGuard] },
  { path: '**', redirectTo: 'orders' },
];
