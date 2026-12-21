/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{vue,ts}'],
  theme: {
    extend: {
      colors: {
        bg: 'rgb(var(--lt-bg-rgb) / <alpha-value>)',
        surface: 'rgb(var(--lt-surface-rgb) / <alpha-value>)',
        'surface-soft': 'rgb(var(--lt-surface-soft-rgb) / <alpha-value>)',
        line: 'rgb(var(--lt-line-rgb) / <alpha-value>)',
        'line-strong': 'rgb(var(--lt-line-strong-rgb) / <alpha-value>)',
        ink: 'rgb(var(--lt-ink-rgb) / <alpha-value>)',
        'ink-2': 'rgb(var(--lt-ink-2-rgb) / <alpha-value>)',
        muted: 'rgb(var(--lt-muted-rgb) / <alpha-value>)',
        faint: 'rgb(var(--lt-faint-rgb) / <alpha-value>)',
        accent: 'rgb(var(--lt-accent-rgb) / <alpha-value>)',
        danger: 'rgb(var(--lt-red-rgb) / <alpha-value>)',
        success: 'rgb(var(--lt-green-rgb) / <alpha-value>)',
        amber: 'rgb(var(--lt-amber-rgb) / <alpha-value>)',
      },
      fontFamily: {
        sans: ['var(--lt-sans)'],
        mono: ['var(--lt-mono)'],
      },
    },
  },
  plugins: [],
}
