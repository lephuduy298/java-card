import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpContext, HttpContextToken, HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Router, CanActivateFn, CanMatchFn } from '@angular/router';
import { firstValueFrom, catchError, throwError } from 'rxjs';

const restoreProbe=new HttpContextToken<boolean>(()=>false);
export type Role = 'ADMIN' | 'USER';
export interface UserCard { id:string; cardHandle:string; cardCode:string; }
export interface User { phoneNumber?:string|null;activationRequired?:boolean;id: number; username: string; displayName: string; enabled: boolean; roles: Role[]; card?:UserCard|null; }
@Injectable({providedIn: 'root'})
export class CsrfState { token = ''; header = 'X-CSRF-TOKEN'; }
@Injectable({providedIn: 'root'})
export class SessionState { readonly user = signal<User | null>(null); }

@Injectable({providedIn: 'root'})
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly csrf = inject(CsrfState);
  readonly user = inject(SessionState).user;
  async restore(): Promise<void> {
    try { this.user.set(await firstValueFrom(this.http.get<User>('/api/v1/me',{context:new HttpContext().set(restoreProbe,true)}))); }
    catch { this.user.set(null); }
  }
  async refreshCsrf(): Promise<void> {
    const token = await firstValueFrom(this.http.get<{token: string; headerName: string}>('/api/v1/auth/csrf'));
    this.csrf.token = token.token; this.csrf.header = token.headerName;
  }
  async login(username: string, password: string): Promise<void> {
    await this.refreshCsrf();
    const user = await firstValueFrom(this.http.post<User>('/api/v1/auth/login', {username,password}));
    this.user.set(user);
    await this.refreshCsrf();
  }
  async logout(): Promise<void> {
    await this.refreshCsrf();
    await firstValueFrom(this.http.post('/api/v1/auth/logout', {}));
    this.user.set(null); this.csrf.token = '';
  }
  hasRole(role: Role): boolean { return this.user()?.roles.includes(role) ?? false; }
  home(): string { return '/overview'; }
  readApi(path: string): string {
    return this.hasRole('ADMIN') ? path : path.replace('/api/v1/', '/api/v1/customer/workspace/').replace('/workspace/admin/users', '/workspace/users');
  }
}

export const securityInterceptor: HttpInterceptorFn = (req, next) => {
  const csrf = inject(CsrfState), router = inject(Router), session = inject(SessionState);
  // API is same-origin through the proxy. Never attach a token to another host.
  if (req.url.startsWith('/api/') && !['GET','HEAD','OPTIONS'].includes(req.method) && csrf.token) {
    req = req.clone({setHeaders: {[csrf.header]: csrf.token}});
  }
  return next(req).pipe(catchError((error: HttpErrorResponse) => {
    if (req.url.startsWith('/api/') && error.status === 401 && !req.url.includes('/auth/login')) {
      session.user.set(null); csrf.token = '';
      if (!req.context.get(restoreProbe) && router.url !== '/login') void router.navigateByUrl('/login');
    }
    return throwError(() => error);
  }));
};
export const signedIn: CanActivateFn = () => inject(AuthService).user() ? true : inject(Router).createUrlTree(['/login']);
export const adminOnly: CanActivateFn = () => inject(AuthService).hasRole('ADMIN') ? true : inject(Router).createUrlTree(['/overview']);
export const adminCards: CanMatchFn = () => inject(AuthService).hasRole('ADMIN');
export const accountHome: CanActivateFn = () => inject(Router).createUrlTree([inject(AuthService).home()]);
export function errorMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0 || error.status === 502 || error.status === 503 || error.status === 504)
      return 'Chưa kết nối được máy chủ. Kiểm tra backend rồi thử lại.';
    return error.error?.message ?? 'Yêu cầu chưa thực hiện được. Vui lòng thử lại.';
  }
  return 'Có lỗi xảy ra. Vui lòng thử lại.';
}
