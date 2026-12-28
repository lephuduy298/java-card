import {AccountCodeComponent} from './account-code';
import {IssuanceRequestComponent} from './issuance-request';
import { Routes } from '@angular/router';
import { signedIn, adminOnly, adminCards, accountHome } from './auth';
import { LoginComponent } from './login';
import { ShellComponent } from './shell';
import { OverviewComponent } from './pages';
import {UsersComponent} from './users';
import {TransactionsComponent} from './transactions';
import {ReportsComponent} from './reports';
import {CatalogComponent} from './catalog';
import {CardsComponent} from './cards';
import {CardDetailComponent} from './card-detail';
import {OwnCardComponent} from './own-card';
export const routes: Routes = [
  {path:'activate',component:AccountCodeComponent},
  {path: 'login', component: LoginComponent},
  {path: '', component: ShellComponent, canActivate: [signedIn], canActivateChild: [signedIn], children: [
    {path: 'overview', component: OverviewComponent},
    {path: 'cards', component: CardsComponent, canMatch: [adminCards]},
    {path: 'cards', component: OwnCardComponent},
    {path: 'issuance-requests/new', component: IssuanceRequestComponent, canActivate: [adminOnly]},
    {path: 'cards/:id', component: CardDetailComponent},
    {path: 'account', redirectTo: 'users', pathMatch: 'full'},
    {path: 'users', component: UsersComponent, canActivate: [adminOnly]},
    {path: 'transactions', component: TransactionsComponent},
    {path: 'reports', component: ReportsComponent, canActivate: [adminOnly]},
    {path: 'catalog', component: CatalogComponent, canActivate: [adminOnly]},
    {path: '', pathMatch: 'full', component: OverviewComponent, canActivate: [accountHome]}
  ]},
  {path: '**', redirectTo: ''}
];
