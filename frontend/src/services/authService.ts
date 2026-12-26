import { api } from './apiClient'
import { LoginResponse, User } from '../types/api'

export const authService = {
  async changePassword(currentPassword: string, newPassword: string): Promise<boolean> {
    return api.post<boolean>('/auth/change-password', { currentPassword, newPassword })
  },

  async login(username: string, password: string):Promise<LoginResponse> {
    return api.post<LoginResponse>('/auth/login', { username, password }, { anonymous: true })
  },

  async getCurrentUser(): Promise<User> {
    return api.get<User>('/auth/me')
  },
}
