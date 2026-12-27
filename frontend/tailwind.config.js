/** @type {import('tailwindcss').Config} */
export default {
  content: ['./index.html', './src/**/*.{js,jsx,ts,tsx}'],
  theme: {
    extend: {
      colors: {
        canvas: '#060A13',
        surface: {
          DEFAULT: '#0B1120',
          elevated: '#111A2E',
          hover: '#16213A',
        },
        line: '#1E2C47',
        lime: {
          electric: '#A3E635',
          glow: '#B6F532',
        },
        violet: {
          subtle: '#8B5CF6',
          soft: '#A78BFA',
        },
      },
      fontFamily: {
        display: ['"Space Grotesk"', 'Inter', 'system-ui', 'sans-serif'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
        mono: ['"JetBrains Mono"', 'ui-monospace', 'monospace'],
      },
      boxShadow: {
        lime: '0 0 0 1px rgba(163, 230, 53, 0.35), 0 8px 30px -10px rgba(163, 230, 53, 0.25)',
        card: '0 10px 35px -18px rgba(0, 0, 0, 0.75)',
      },
    },
  },
  plugins: [],
};
