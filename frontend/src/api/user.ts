import { get, put, upload } from '@/utils/request'
import type { AvatarResultVO, ChangePasswordDTO, UpdateProfileDTO, UserVO } from '@/types/api'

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
