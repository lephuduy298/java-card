import {IssuanceRequestComponent} from './issuance-request';
import { Routes } from '@angular/router';
import { signedIn, adminOnly } from './auth';
import { LoginComponent } from './login';
import { ShellComponent } from './shell';
import { OverviewComponent, RoadmapComponent } from './pages';
import {UsersComponent} from './users';
import {TransactionsComponent} from './transactions';
import {ReportsComponent} from './reports';
import {ReconciliationComponent} from './reconciliation';
import {AuditComponent} from './audit';
import {DevicesComponent} from './devices';
import {CatalogComponent} from './catalog';
import {CardsComponent,CardDetailComponent} from './cards';
export const routes: Routes = [
  {path: 'login', component: LoginComponent},
  {path: '', component: ShellComponent, canActivate: [signedIn], canActivateChild: [signedIn], children: [
    {path: 'overview', component: OverviewComponent},
    {path: 'cards', component: CardsComponent},
    {path: 'issuance-requests/new', component: IssuanceRequestComponent},
    {path: 'cards/:id', component: CardDetailComponent},
    {path: 'users', component: UsersComponent, canActivate: [adminOnly]},
    {path: 'transactions', component: TransactionsComponent},
    {path: 'reports', component: ReportsComponent},
    {path: 'reconciliation', component: ReconciliationComponent},
    {path: 'audit-logs', component: AuditComponent},
    {path: 'devices', component: DevicesComponent, canActivate: [adminOnly]},
    {path: 'catalog', component: CatalogComponent},
    {path: 'roadmap', component: RoadmapComponent},
    {path: '', pathMatch: 'full', redirectTo: 'overview'}
  ]},
  {path: '**', redirectTo: 'overview'}
];
