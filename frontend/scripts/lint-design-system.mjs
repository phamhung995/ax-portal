// Design System v3.0 (OneDrive / Fluent) lint gate.
// Cập nhật 08/12/2026: canvas xám ấm #1b1b1b, card #262626, accent xanh
// Fluent #479ef5, nút chính pill gradient xanh–tím (gradient CHỈ được ở
// tokens.css cho nút chính + shimmer skeleton), font Segoe UI.
// Giá trị thời Linear (#08090a, #5e6ad2, #828fff, pill trắng ngà...) bị
// cấm để không len lỏi lại. Bóng mềm Fluent + blur nhẹ header được phép.
//
// The v2.0 replacement was done by text search, and every pass missed one
// notation (hex, then rgb(), then old rgb triples, then JS colour arrays).
// This gate is the thorough fix: it fails the build-time lint when any
// remnant of the old neon/glass/bokeh system reappears in frontend/src,
// so a regression is caught by the machine instead of by eye.
//
// Run:  npm run lint:design-system   (also runs inside `npm run lint`)
// Exit 0 = clean, exit 1 = violations listed with file:line.
import { readdirSync, readFileSync, statSync } from 'node:fs'
import { join, relative } from 'node:path'

const SRC = new URL('../src', import.meta.url).pathname
const EXTENSIONS = new Set(['.vue', '.css', '.js', '.ts'])
// Test fixtures deliberately feed arbitrary hex values to the colour picker.
const SKIP_FILES = new Set(['components.test.js'])

// [label, regex] — every pattern is one notation the old system used.
const BANNED = [
  ['old hex #67e8f9 (cyan)', /#67e8f9/i],
  ['old hex #100d2b (purple canvas)', /#100d2b/i],
  ['old hex #090626 (banner purple)', /#090626/i],
  ['old hex #a58aef (violet)', /#a58aef/i],
  ['old hex #9ce8d0 (mint)', /#9ce8d0/i],
  ['old hex #ffacc4 (rose)', /#ffacc4/i],
  ['old hex #f3d28c (amber)', /#f3d28c/i],
  ['old hex #38bdf8 (sky)', /#38bdf8/i],
  ['old hex #f472b6 (pink)', /#f472b6/i],
  ['old hex #facc15 (yellow)', /#facc15/i],
  ['old hex #12121a (dark fallback)', /#12121a/i],
  ['superseded v2.0 surface #14161a (now #171819)', /#14161a/i],
  ['superseded v2.0 raised #1d1f24 (now #212224)', /#1d1f24/i],
  ['superseded v2.0 text #e8e9eb (spec #f7f8f8)', /#e8e9eb/i],
  ['superseded v2.0 secondary #9a9da6 (now #a6abb3)', /#9a9da6/i],
  ['superseded v2.0 muted #6b6f78 (spec #8a8f98)', /#6b6f78/i],
  ['superseded v2.0 success #4cc38a (spec #27a644)', /#4cc38a/i],
  ['superseded violet #8b93e8 (spec #828fff)', /#8b93e8/i],
  ['non-spec chart tint #a8aee9', /#a8aee9/i],
  ['old blue code text #c4dbf1', /#c4dbf1/i],
  ['old blue rgb 6 14 32', /6\s+14\s+32/],
  ['old blue rgb 186 204 228', /186\s+204\s+228/],
  ['old success rgb 76 195 138 (spec #27a644)', /76\s+195\s+138/],
  ['old hex #f87171 (red fallback)', /#f87171/i],
  ['old hex #fbbf24 (amber fallback)', /#fbbf24/i],
  ['old hex #f28bb0 (pink chart)', /#f28bb0/i],
  ['old hex #f2c879 (amber chart)', /#f2c879/i],
  ['old rgb 103 232 249 (cyan)', /103\s+232\s+249/],
  ['old rgb 133 234 255 (light cyan)', /133\s+234\s+255/],
  ['old rgb 16 13 43 (purple)', /16\s+13\s+43/],
  ['old rgb 156 232 208 (mint)', /156\s+232\s+208/],
  ['old rgb 243 210 140 (amber)', /243\s+210\s+140/],
  ['old rgb 255 172 196 (rose)', /255\s+172\s+196/],
  ['old rgb 165 138 239 (violet)', /165\s+138\s+239/],
  ['old rgb 15 32 62 (dark blue)', /15\s+32\s+62/],
  ['old rgb 5 8 26 (dark navy)', /5\s+8\s+26/],
  ['old rgb 3 5 23 (dark navy)', /3\s+5\s+23/],
  ['pre-2026-12 canvas #010102 (now #08090a)', /#010102/i],
  ['pre-2026-12 surface-1 #0f1011 (now #101112)', /#0f1011/i],
  ['pre-2026-12 surface-2 #141516 (now #171819)', /#141516/i],
  ['pre-2026-12 surface-3 #18191a (now #1c1c1d)', /#18191a/i],
  ['pre-2026-12 surface-4 #191a1b (now #212224)', /#191a1b/i],
  ['pre-2026-12 hairline #23252a (now white 8%)', /#23252a/i],
  ['pre-2026-12 hairline-strong #34343a (now white 13%)', /#34343a/i],
  ['pre-2026-12 hairline-tertiary #3e3e44 (now white 18%)', /#3e3e44/i],
  // Phân vùng layout không đường kẻ (07/12/2026): sidebar + GNB liền nền
  // canvas, nội dung chính nổi bằng lề/bo góc/sắc độ/bóng — token viền
  // phân vùng cũ không được quay lại ở bất kỳ file nào.
  ['token viền phân vùng cũ (layout không đường kẻ, dùng sắc độ/bóng/lề)', /--ds-color-(sidebar|header|main)-border/],
  ['gradient ngoài tokens.css/skeleton (chỉ nút chính + shimmer được gradient)', /linear-gradient|radial-gradient/],
  ['Linear-era canvas #08090a (nay #1b1b1b)', /#08090a/i],
  ['Linear-era indigo #5e6ad2 (nay xanh Fluent #479ef5)', /#5e6ad2/i],
  ['Linear-era indigo hover #828fff (nay #62abf5)', /#828fff/i],
  ['Linear-era pill trắng ngà #e5e5e6 (nay gradient xanh–tím)', /#e5e5e6/i],
  ['glow shadow', /box-shadow:[^;]*0 0 (6|8|14|16)px/],
  ['bokeh', /\bbokeh\b/i],
  ['plexus / ambient orb', /ambient-(orb|plexus|node)|plexus-glow/],
]

function walk(dir, out = []) {
  for (const entry of readdirSync(dir)) {
    const path = join(dir, entry)
    if (statSync(path).isDirectory()) walk(path, out)
    else if (EXTENSIONS.has(entry.slice(entry.lastIndexOf('.')))) out.push(path)
  }
  return out
}

// ── Hệ vai trò chữ + màu (07/12/2026) ─────────────────────────────────────
// Chữ: thang cỡ duy nhất 11/12/13/14/16/20/28 qua token --ds-text-size-*
// hoặc class vai trò .p-title-*/.p-body/.p-caption/...; cấm hard-code cỡ,
// cỡ lẻ .5, font-family ngoài token, weight 700/800/bold (nhấn dùng 600).
// Màu: indigo chỉ là "bấm được hoặc đang chọn"; cấm rgb/hex indigo thô và
// alias trá hình ngoài tokens.css; cấm accent cho selector tên mục/tiêu đề/
// số liệu ngoài hover/focus/active/selected; cấm success/warning trang trí
// cho KPI/số liệu.
// Ngoại lệ có lý do (không để sót ngầm):
// - PrismColorPicker: preset là dữ liệu màu hex người dùng chọn, không phải
//   màu giao diện — phải giữ hex để parse hue/saturation.
// - PrismAvatar/PrismAvatarGroup: fontSize tỉ lệ theo kích thước avatar
//   (chữ cái đầu tên), không phải vai trò chữ nội dung.
// - .kpi-value--warning: số việc cần xử lý (chờ duyệt) chỉ vàng khi > 0,
//   binding điều kiện trong HomeView — màu mang ý nghĩa, không trang trí.
// - Sao đánh giá (.p-star-fill, .dtl-star, chart-kpi-star): vàng là quy ước sao.
// - Delta tăng/giảm (.p-stat-delta--up/down): xanh/đỏ là hướng biến động, có nghĩa.
const ROLE_EXCEPTIONS = new Set(['PrismAvatar.vue', 'PrismAvatarGroup.vue', 'PrismColorPicker.vue'])

// ── Light mode (07/12/2026): cấm màu ghi cứng ngoài tokens.css ───────────
// Mọi màu giao diện phải qua token --ds-* (block dark :root + light
// :root[data-theme='light']) hoặc color-mix từ token ngữ nghĩa; ghi cứng
// hex / trắng-đen alpha / rgb màu thô sẽ sai ở một trong hai theme.
// Ngoại lệ có lý do (không để sót ngầm):
// - PrismColorPicker: preset là dữ liệu màu người dùng chọn (ROLE_EXCEPTIONS).
// - RichTextEditor/imageCompress: ctx.fillStyle '#fff' làm phẳng ảnh JPEG
//   trên canvas — màu của ảnh xuất ra, không phải màu giao diện.
// - Khung email AI News + banner robot Home: đã token hoá
//   (--ds-email-*/--ds-banner-background) nên không cần ngoại lệ nữa.
const COLOR_EXCEPTIONS = new Set(['PrismColorPicker.vue', 'RichTextEditor.vue', 'imageCompress.ts'])
const COLOR_BANNED = [
  ['hex ghi cứng ngoài tokens.css (dùng token --ds-*)', /#[0-9a-fA-F]{3,8}\b/],
  ['trắng/đen alpha ghi cứng (dùng --ds-overlay-*/--ds-scrim-*)', /rgba?\(\s*(255|0)[\s,/]/],
  ['rgb màu thô (dùng token ngữ nghĩa + color-mix)', /rgba?\(\s*\d+[\s,]+\d+[\s,]+\d+/],
  ['token màu cũ --color-* (dùng --ds-color-*)', /var\(--color-/],
]
const ROLE_BANNED = [
  ['hard-code font-size (dùng token --ds-text-size-* / class vai trò)', /font-size:\s*[\d.]+(px|em|rem)/],
  ['hard-code font shorthand size (dùng token vai trò)', /\bfont:\s*(?:\d{3}\s+)?[\d.]+px/],
  ['hard-code font-family (dùng --ds-font-sans/mono)', /font-family:(?!\s*(var\(|inherit))/],
  ['weight 700/800/bold (nhấn dùng 600 qua token)', /font-weight:\s*(700|800|bold)\b|\bfont:\s*(700|800|bold)\s/],
  ['raw accent rgb (dùng --ds-color-accent / color-mix)', /rgb\(71[\s,]+158[\s,]+245|rgba\(71,/],
  ['raw accent hex (dùng --ds-color-accent)', /#479ef5/i],
  ['alias màu trá hình (dùng màu ngữ nghĩa/vai trò)', /--ds-color-(cyan|teal|violet|mint|rose|amber|indigo)-\d+/],
  ['inline fontSize px (dùng class vai trò)', /fontSize:\s*['"`]?[\d.]+px/],
  // Type harmony (08/12/2026, AI News as reference): in-screen scale is
  // 12/13/14/16 sans, KPI 20, page title 28 only. No uppercase eyebrow
  // labels, no mono for labels/KPI numbers (mono = code/ID/count only).
  ['nhãn uppercase (nhãn dùng 12 semibold sans, như AI News)', /text-transform:\s*uppercase/],
  ['mono cho nhãn/KPI (mono chỉ cho code/ID/số đếm nhỏ)', /--ds-text-size-(eyebrow|kpi)[^;]*--ds-font-mono/],
  // 20px title-page is auth-screen only; in-app titles are 16 semibold,
  // page title 28 (--ds-text-size-page-title), KPI number 20 (--ds-text-size-kpi).
  ['title-page 20px trong app (tiêu đề popup/detail 16, KPI dùng --ds-text-size-kpi)', /--ds-text-size-title-page/],
]

let violations = 0
for (const file of walk(SRC)) {
  const base = file.split('/').pop()
  if (SKIP_FILES.has(base)) continue
  const content = readFileSync(file, 'utf8')
  const lines = content.split('\n')
  lines.forEach((line, i) => {
    for (const [label, re] of BANNED) {
      if (label.startsWith('gradient') && (base === 'tokens.css' || line.includes('.p-skeleton::after'))) continue
      if (re.test(line)) {
        console.error(`${relative(process.cwd(), file)}:${i + 1}: ${label}`)
        violations++
      }
    }
    if (base !== 'tokens.css' && !COLOR_EXCEPTIONS.has(base)
        && !/^\s*(\/\/|\/\*|\*)/.test(line)) {
      for (const [label, re] of COLOR_BANNED) {
        if (re.test(line)) {
          console.error(`${relative(process.cwd(), file)}:${i + 1}: ${label}`)
          violations++
        }
      }
    }
    if (base !== 'tokens.css' && !ROLE_EXCEPTIONS.has(base)) {
      for (const [label, re] of ROLE_BANNED) {
        // title-page exceptions: auth screens, OTP digits, .p-title-page def.
        if (label.startsWith('title-page')
            && (file.includes('/auth/') || base === 'PrismOtpInput.vue'
                || line.includes('.p-title-page'))) continue
        if (re.test(line)) {
          console.error(`${relative(process.cwd(), file)}:${i + 1}: ${label}`)
          violations++
        }
      }
    }
  })
  // Accent/saturated colour by selector role (rule-level, not line-level).
  if (base !== 'tokens.css') {
    for (const m of content.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
      const selector = m[1].trim().split('\n').pop().trim()
      const body = m[2]
      const interactive = /hover|focus|active|selected|is-on|checked|link|subscribed|voted|liked|own|today|current|dragover/i.test(selector)
      if (!interactive && /color:\s*var\(--ds-color-accent\)/.test(body)
          && /(name|title|rating|kpi|stat|rank)/i.test(selector)) {
        console.error(`${relative(process.cwd(), file)}: accent cho tên/tiêu đề/số liệu ngoài trạng thái tương tác — ${selector}`)
        violations++
      }
      // Control text must use --ds-text-size-control(-dense), never the
      // 16px title token (bug 08/12/2026: MCP dependency placeholder).
      if (/font-size:\s*var\(--ds-text-size-title-dialog\)/.test(body)
          && /(input|placeholder|combobox|select|textarea|field|control)/i.test(selector)) {
        console.error(`${relative(process.cwd(), file)}: chữ control dùng token tiêu đề 16px (dùng --ds-text-size-control) — ${selector}`)
        violations++
      }
      if (/color:\s*var\(--ds-color-(success|warning)\)/.test(body)
          && /(kpi|stat-value|stat-number)/i.test(selector)
          && !/kpi-value--warning|star/i.test(selector)) {
        console.error(`${relative(process.cwd(), file)}: màu bão hoà trang trí cho KPI/số liệu — ${selector}`)
        violations++
      }
    }
  }
  // Khung cố định, cuộn bên trong (07/12/2026): chỉ shell được cao theo
  // viewport (100dvh); màn trong card dùng height:100% + vùng cuộn con,
  // không tự tính calc(100vh - header). Ngoại lệ có lý do: màn guest
  // (login/register/quên mật khẩu — ngoài shell, cao trọn trang), dialog/
  // drawer của design system (lớp nổi theo viewport) và max-height dialog
  // ở main.css.
  const FRAME_EXCEPTIONS = new Set([
    'AppShell.vue', 'LoginView.vue', 'RegisterView.vue',
    'ForgotPasswordView.vue', 'ResetPasswordView.vue',
    'components.css', 'main.css',
  ])
  if (!FRAME_EXCEPTIONS.has(base)) {
    lines.forEach((line, i) => {
      if (/^\s*(\/\/|\/\*|\*)/.test(line)) return
      if (/100(dvh|svh|vh)\b/.test(line)) {
        console.error(`${relative(process.cwd(), file)}:${i + 1}: chiều cao viewport ngoài shell (khung cố định: height:100% trong card, cuộn ở vùng con)`)
        violations++
      }
    })
  }
  // Layout không đường kẻ phân vùng (07/12/2026): ba vùng lớn của shell
  // (.nx-header GNB, .nx-sidebar, .nx-main khối nội dung nổi) không được
  // khai border cắt vùng; tách bằng nền canvas chung + lề/bo góc/sắc
  // độ/bóng. Border ở component nhỏ bên trong (panel, nút, badge) vẫn ok.
  if (base === 'AppShell.vue') {
    for (const m of content.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
      const selector = m[1].trim().split('\n').pop().trim()
      if (!/^\.nx-(header|sidebar|main)(\s|,|$)/.test(selector)) continue
      const border = m[2].match(/border(?:-(?:top|right|bottom|left))?\s*:\s*([^;]+)/)
      if (border && !/^(none|0)\b/.test(border[1].trim())) {
        console.error(`${relative(process.cwd(), file)}: đường kẻ phân vùng trên ${selector} — layout tách bằng bố cục/sắc độ/bóng, không border`)
        violations++
      }
    }
  }
}

if (violations > 0) {
  console.error(`\nlint:design-system: ${violations} violation(s) — old design system remnants found.`)
  process.exit(1)
}
console.log('lint:design-system: clean — no old design system remnants, no hard-coded colours outside tokens.css.')
