import { bootstrapApplication } from '@angular/platform-browser';
import { provideAppInitializer, inject } from '@angular/core';
import { provideRouter } from '@angular/router';
import { provideHttpClient, withInterceptors, withNoXsrfProtection } from '@angular/common/http';
import { AppComponent } from './app/app';
import { routes } from './app/routes';
import { AuthService, securityInterceptor } from './app/auth';

bootstrapApplication(AppComponent, {
  providers: [provideRouter(routes), provideHttpClient(withNoXsrfProtection(), withInterceptors([securityInterceptor])),
    provideAppInitializer(() => inject(AuthService).restore())]
}).catch(() => { document.body.textContent = 'Không thể khởi động giao diện quản trị. Vui lòng tải lại trang.'; });
