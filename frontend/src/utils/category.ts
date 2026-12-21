export interface CategoryTheme {
  color: string
  bg: string
  border: string
  icon: string
}

const THEMES = {
  birthday: { color: '#B83A5E', bg: '#FBEAEF', border: '#F2C9D5', icon: 'gift' },
  document: { color: '#2563EB', bg: '#EAF0FE', border: '#C8D7FB', icon: 'id-card' },
  vehicle: { color: '#A45B08', bg: '#FBF0DF', border: '#EED7B0', icon: 'car' },
  anniversary: { color: '#9A3F86', bg: '#F8EAF4', border: '#EAC6DE', icon: 'heart' },
  medicine: { color: '#0F7B63', bg: '#E6F4EF', border: '#BEE2D7', icon: 'pill' },
  appliance: { color: '#5446B8', bg: '#EEECFA', border: '#D0CBF3', icon: 'appliance' },
  other: { color: '#586170', bg: '#EEF0F2', border: '#D9DDE2', icon: 'tag' },
} satisfies Record<string, CategoryTheme>

const PRESET_BY_ID: Record<string, CategoryTheme> = {
  '00000000-0000-4000-8000-000000000001': THEMES.birthday,
  '00000000-0000-4000-8000-000000000002': THEMES.document,
  '00000000-0000-4000-8000-000000000003': THEMES.vehicle,
  '00000000-0000-4000-8000-000000000004': THEMES.anniversary,
  '00000000-0000-4000-8000-000000000005': THEMES.other,
  '00000000-0000-4000-8000-000000000006': THEMES.medicine,
  '00000000-0000-4000-8000-000000000007': THEMES.appliance,
}

const PRESET_BY_NAME: Record<string, CategoryTheme> = {
  生日: THEMES.birthday,
  证件: THEMES.document,
  车辆保养: THEMES.vehicle,
  纪念日: THEMES.anniversary,
  药品: THEMES.medicine,
  家电数码: THEMES.appliance,
  其他: THEMES.other,
}

const FALLBACK_THEMES: CategoryTheme[] = [
  { ...THEMES.medicine, icon: 'tag' },
  { ...THEMES.document, icon: 'layers' },
  { ...THEMES.vehicle, icon: 'bell' },
  { ...THEMES.anniversary, icon: 'calendar' },
  { ...THEMES.appliance, icon: 'sun' },
  { ...THEMES.birthday, icon: 'heart' },
]

function hashString(value: string): number {
  let hash = 0
  for (let i = 0; i < value.length; i++) {
    hash = (hash * 31 + value.charCodeAt(i)) >>> 0
  }
  return hash
}

export function categoryTheme(categoryId?: string | null, categoryName?: string | null): CategoryTheme {
  if (categoryId && PRESET_BY_ID[categoryId]) return PRESET_BY_ID[categoryId]
  if (categoryName && PRESET_BY_NAME[categoryName]) return PRESET_BY_NAME[categoryName]
  const seed = categoryId || categoryName || 'other'
  return FALLBACK_THEMES[hashString(seed) % FALLBACK_THEMES.length]
}
