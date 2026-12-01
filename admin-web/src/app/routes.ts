import {IssuanceRequestComponent} from './issuance-request';
import { Routes } from '@angular/router';
import { signedIn, adminOnly } from './auth';
import { LoginComponent } from './login';
import { ShellComponent } from './shell';
import { OverviewComponent, RoadmapComponent, UsersComponent } from './pages';
import {CardsComponent,CardDetailComponent} from './cards';
export const routes: Routes = [
  {path: 'login', component: LoginComponent},
  {path: '', component: ShellComponent, canActivate: [signedIn], canActivateChild: [signedIn], children: [
    {path: 'overview', component: OverviewComponent},
    {path: 'cards', component: CardsComponent},
    {path: 'issuance-requests/new', component: IssuanceRequestComponent},
    {path: 'cards/:id', component: CardDetailComponent},
    {path: 'users', component: UsersComponent, canActivate: [adminOnly]},
    {path: 'roadmap', component: RoadmapComponent},
    {path: '', pathMatch: 'full', redirectTo: 'overview'}
  ]},
  {path: '**', redirectTo: 'overview'}
];
