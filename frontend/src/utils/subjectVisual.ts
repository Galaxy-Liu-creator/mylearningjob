import type { SubjectVO } from '@/api/subject'

export interface SubjectVisual {
  coverUrl: string
  accent: string
  label: string
}

export const GENERAL_SUBJECT_COVER = '/subject-covers/general-study.svg'

const VISUAL_RULES: Array<{ pattern: RegExp; visual: SubjectVisual }> = [
  {
    pattern: /网络|network/i,
    visual: { coverUrl: '/subject-covers/computer-network.svg', accent: '#72d5c4', label: 'NETWORKS' },
  },
  {
    pattern: /数学|微积分|代数|概率|math/i,
    visual: { coverUrl: '/subject-covers/mathematics.svg', accent: '#e1b866', label: 'MATHEMATICS' },
  },
  {
    pattern: /英语|英文|english/i,
    visual: { coverUrl: '/subject-covers/english.svg', accent: '#9bc4e4', label: 'LANGUAGE' },
  },
  {
    pattern: /计算机|编程|软件|程序|computer|program/i,
    visual: { coverUrl: '/subject-covers/computer-science.svg', accent: '#8ce0d1', label: 'COMPUTING' },
  },
]

function usableCustomCover(coverUrl?: string): string | null {
  if (!coverUrl) return null
  return /^\/api\/public\/files\/[1-9]\d*$/.test(coverUrl) ? coverUrl : null
}

export function resolveSubjectVisual(subject: Pick<SubjectVO, 'name' | 'coverUrl'>): SubjectVisual {
  const matched = VISUAL_RULES.find(({ pattern }) => pattern.test(subject.name))
  const customCover = usableCustomCover(subject.coverUrl)

  if (customCover) {
    return {
      coverUrl: customCover,
      accent: matched?.visual.accent ?? '#9bd6cc',
      label: matched?.visual.label ?? 'SUBJECT',
    }
  }

  return matched?.visual ?? {
    coverUrl: GENERAL_SUBJECT_COVER,
    accent: '#9bd6cc',
    label: 'SUBJECT',
  }
}
