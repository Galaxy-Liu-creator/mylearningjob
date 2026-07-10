/** 读取当前生效的设计 token 值（供 ECharts 等无法消费 CSS 变量的场景使用） */
export function cssVar(name: string): string {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim()
}
