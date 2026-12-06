import { createApp } from 'vue'
import { createPinia } from 'pinia'

// Self-hosted fonts (DS v2.0 spec: Inter is the closest free substitute for
// Linear Display/Text; JetBrains Mono for code). Bundled by Vite, so they
// work under the strict CSP in index.html (font-src 'self') — Google Fonts
// would be blocked by it, which is why Inter silently fell back to system-ui.
import '@fontsource/inter/400.css'
import '@fontsource/inter/500.css'
import '@fontsource/inter/600.css'
import '@fontsource/inter/700.css'
import '@fontsource/jetbrains-mono/400.css'
import '@fontsource/jetbrains-mono/500.css'

import './design-system/tokens.css'
import './design-system/components.css'
import './assets/main.css'

import App from './App.vue'
import router from './router'

const app = createApp(App)

app.use(createPinia())
app.use(router)

app.mount('#app')
