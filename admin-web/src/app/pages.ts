import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from './auth';

@Component({
  imports: [RouterLink],
  templateUrl: './overview.html',
  styleUrl: './overview.css'
})
export class OverviewComponent { readonly auth=inject(AuthService); }
