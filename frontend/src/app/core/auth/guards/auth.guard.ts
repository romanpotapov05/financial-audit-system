import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { AuthService } from '../services/auth.service';

export const authGuard: CanActivateFn = () => {
  const authService = inject(AuthService);
  const router = inject(Router);

  if (authService.isAuthenticated()) {
    return true;
  }

  if (authService.getToken()) {
    return authService.loadCurrentUser().pipe(
      map(() => true),
      catchError(() => {
        authService.logout();
        return of(false);
      })
    );
  }

  return router.createUrlTree(['/login']);
};