/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{vue,ts}'],
  theme: {
    extend: {
      colors: {
        bg: 'var(--lt-bg)',
        surface: 'var(--lt-surface)',
        'surface-soft': 'var(--lt-surface-soft)',
        line: 'var(--lt-line)',
        'line-strong': 'var(--lt-line-strong)',
        ink: 'var(--lt-ink)',
        'ink-2': 'var(--lt-ink-2)',
        muted: 'var(--lt-muted)',
        faint: 'var(--lt-faint)',
        accent: 'var(--lt-accent)',
        danger: 'var(--lt-red)',
        success: 'var(--lt-green)',
        amber: 'var(--lt-amber)',
      },
      fontFamily: {
        sans: ['var(--lt-sans)'],
        mono: ['var(--lt-mono)'],
      },
    },
  },
  plugins: [],
}
