import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, tap } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  AuthResponse,
  CurrentUserResponse,
  LoginRequest,
  RegisterRequest,
  UserRole
} from '../models/auth.models';

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly TOKEN_KEY = 'fas_access_token';
  private readonly apiUrl = `${environment.apiUrl}/auth`;

  private readonly _currentUser = signal<CurrentUserResponse | null>(null);
  readonly currentUser = this._currentUser.asReadonly();
  readonly isAuthenticated = computed(() => this._currentUser() !== null);

  

  // 1. login(request: LoginRequest): Observable<AuthResponse>
  //    POST `${this.apiUrl}/login` + pipe(tap(...)) -> handleAuthSuccess

  // 2. register(request: RegisterRequest): Observable<AuthResponse>
  //    POST `${this.apiUrl}/register` + pipe(tap(...)) -> handleAuthSuccess

  // 3. loadCurrentUser(): Observable<CurrentUserResponse>
  //    GET `${this.apiUrl}/me` + pipe(tap(user => this._currentUser.set(user)))

  // 4. logout(): void
  //    localStorage.removeItem(this.TOKEN_KEY), сброс _currentUser в null, router.navigate(['/login'])

  // 5. getToken(): string | null

  // 6. hasRole(role: UserRole): boolean

  // 7. private handleAuthSuccess(response: AuthResponse): void
  //    localStorage.setItem(this.TOKEN_KEY, response.accessToken)
  //    this._currentUser.set({ email: response.email, roles: response.roles })
}