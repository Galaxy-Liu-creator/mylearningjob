import { del, get, post, put, upload } from '@/utils/request'
import type { AvatarResultVO, ChangePasswordDTO, LoginLogVO, UpdateProfileDTO, UserVO } from '@/types/api'

export type BindingChannel = 'EMAIL' | 'PHONE'

/** 2.1 当前用户信息 */
export function getMe(): Promise<UserVO> {
  return get<UserVO>('/api/users/me')
}

/** 2.2 更新资料 */
export function updateMe(data: UpdateProfileDTO): Promise<UserVO> {
  return put<UserVO>('/api/users/me', data)
}

/** 2.3 修改密码 */
export function changePassword(data: ChangePasswordDTO): Promise<null> {
  return put<null>('/api/users/me/password', data)
}

/** 2.4 上传头像 */
export function uploadAvatar(file: File): Promise<AvatarResultVO> {
  const form = new FormData()
  form.append('file', file)
  return upload<AvatarResultVO>('/api/users/me/avatar', form)
}

/** 2.5 发送绑定验证码（演示环境：验证码在后端日志查看） */
export function sendVerifyCode(data: { channel: BindingChannel; target: string }): Promise<null> {
  return post<null>('/api/users/me/verify-code', data)
}

/** 2.6 校验并绑定/更换 */
export function bindAccount(data: { channel: BindingChannel; target: string; code: string }): Promise<UserVO> {
  return post<UserVO>('/api/users/me/binding', data)
}

/** 2.7 解绑 */
export function unbindAccount(channel: BindingChannel): Promise<UserVO> {
  return del<UserVO>(`/api/users/me/binding/${channel}`)
}

/** 2.8 最近登录记录（最多 5 条） */
export function getLoginLogs(): Promise<LoginLogVO[]> {
  return get<LoginLogVO[]>('/api/users/me/login-logs')
}

/** 2.9 注销账号（需密码确认） */
export function deleteAccount(password: string): Promise<null> {
  return del<null>('/api/users/me', { data: { password } })
}
