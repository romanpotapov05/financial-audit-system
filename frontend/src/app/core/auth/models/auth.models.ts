export type UserRole = 'ADMIN' | 'MANAGER' | 'AUDITOR' | 'AUDITEE';

export interface LoginRequest {
    email: string;
    password: string;
}

export interface RegisterRequest {
    email: string;
    password: string;
    firstName: string;
    lastName: string;
    departmentId: number;
}

export interface AuthResponse {
    accessToken: string;
    tokenType: string;
    expiresIn: number;
    email: string;
    roles: UserRole[];
}

export interface CurrentUserResponse { 
    email: string;
    roles: UserRole[];
}