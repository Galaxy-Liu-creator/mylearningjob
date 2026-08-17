const FORMULA_PREFIX = /^[\t\r\n ]*[=+\-@]/

export function sanitizeCsvCell(value: string): string {
  return FORMULA_PREFIX.test(value) ? `'${value}` : value
}

export function serializeCsv(header: string[], rows: string[][]): string {
  const escape = (value: string) => `"${sanitizeCsvCell(value).replace(/"/g, '""')}"`
  return [header, ...rows].map((row) => row.map(escape).join(',')).join('\r\n')
}

export function downloadCsv(filename: string, header: string[], rows: string[][]): void {
  const blob = new Blob(['\uFEFF', serializeCsv(header, rows)], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}
