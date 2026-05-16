/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        // Dark trading terminal theme
        surface: {
          50:  '#f8fafc',
          100: '#1a1d2e',  // panel bg
          200: '#0f1117',  // app bg
          300: '#242736',  // card
          400: '#2e3248',  // elevated card
          500: '#3d4267',  // border
        },
        brand: {
          DEFAULT: '#6366f1', // indigo
          light:   '#818cf8',
          dark:    '#4f46e5',
        },
        bull:  { DEFAULT: '#22c55e', light: '#86efac', dark: '#16a34a' },
        bear:  { DEFAULT: '#ef4444', light: '#fca5a5', dark: '#dc2626' },
        warn:  { DEFAULT: '#f59e0b', light: '#fcd34d' },
        info:  { DEFAULT: '#3b82f6', light: '#93c5fd' },
        gold:  '#f59e0b',
        silver:'#94a3b8',
      },
      fontFamily: {
        sans:  ['Inter', 'ui-sans-serif', 'system-ui'],
        mono:  ['JetBrains Mono', 'ui-monospace', 'Consolas'],
      },
      animation: {
        'pulse-fast':   'pulse 0.8s cubic-bezier(0.4,0,0.6,1) infinite',
        'slide-in':     'slideIn 0.3s ease-out',
        'fade-in':      'fadeIn 0.4s ease-out',
        'ticker-scroll':'tickerScroll 30s linear infinite',
      },
      keyframes: {
        slideIn: {
          from: { transform: 'translateX(-20px)', opacity: '0' },
          to:   { transform: 'translateX(0)',     opacity: '1' },
        },
        fadeIn: {
          from: { opacity: '0' },
          to:   { opacity: '1' },
        },
        tickerScroll: {
          from: { transform: 'translateX(100%)' },
          to:   { transform: 'translateX(-100%)' },
        },
      },
      backgroundImage: {
        'gradient-radial':   'radial-gradient(var(--tw-gradient-stops))',
        'gradient-terminal': 'linear-gradient(135deg, #0f1117 0%, #1a1d2e 100%)',
      },
    },
  },
  plugins: [],
}
