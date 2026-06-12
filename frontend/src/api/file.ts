import { upload } from '@/utils/request'
import type { UploadResultVO } from '@/types/api'

/** 6.1 通用文件上传（scene=question|avatar，图片≤5MB） */
export function uploadFile(file: File, scene: 'question' | 'avatar'): Promise<UploadResultVO> {
  const form = new FormData()
  form.append('file', file)
  form.append('scene', scene)
  return upload<UploadResultVO>('/api/files/upload', form)
}
