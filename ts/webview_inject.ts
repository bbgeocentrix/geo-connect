// GEO-CONNECT advanced inject — banners, ads, trackers, cookie banners (safe, no login/form touch)
const BANNER_SELECTORS = [
  "#mobile_interstitial", ".smart-app-banner", ".app-banner", "[id*='app-banner']",
  "a[href*='play.google.com/store']", "a[href*='apps.apple.com']", "a[href*='itunes.apple.com']",
  "[class*='get-app']", "[class*='app-download']", "[id*='download-app']",
];

const AD_SELECTORS = [
  "[id*='google_ads']", "[id*='ad-container']", "[class*='ad-container']", "[class*='adsbygoogle']",
  "ins.adsbygoogle", "[data-ad-client]", "[data-ad-slot]",
  "iframe[src*='doubleclick']", "iframe[src*='googlesyndication']", "iframe[src*='adservice']",
  "div[id^='div-gpt-ad']", "[class*='sponsored']", "[class*='promo-ad']",
  "ytd-ad-slot-renderer", "ytd-banner-promo-renderer", ".ytp-ad-module",
  "[class*='ad-banner']", "[id*='ad_banner']", "[class*='advertisement']",
];

const TRACKER_SELECTORS = [
  "script[src*='googletagmanager']", "script[src*='google-analytics']", "script[src*='gtag']",
  "script[src*='facebook.net/tr']", "script[src*='connect.facebook.net']",
  "script[src*='hotjar']", "script[src*='clarity.ms']", "script[src*='segment.io']",
  "iframe[src*='facebook.com/tr']",
];

const COOKIE_BANNER_SELECTORS = [
  "[id*='cookie-banner']", "[class*='cookie-banner']", "[id*='cookie-consent']",
  "[class*='cookie-consent']", "[id*='gdpr']", "[class*='gdpr-banner']",
  "[aria-label*='cookie']", "#onetrust-banner-sdk", ".cc-banner", ".cookie-notice",
];

const w = window as Window & { __geo?: boolean; __geoCfg?: { ads?: boolean; trackers?: boolean; cookies?: boolean; clean?: boolean } };
if (!w.__geo) {
  w.__geo = true;
  const cfg = w.__geoCfg || { ads: true, trackers: true, cookies: false, clean: true };
  const all: string[] = [];
  if (cfg.clean !== false) all.push(...BANNER_SELECTORS);
  if (cfg.ads) all.push(...AD_SELECTORS);
  if (cfg.trackers) all.push(...TRACKER_SELECTORS);
  if (cfg.cookies) all.push(...COOKIE_BANNER_SELECTORS);
  if (all.length) {
    const style = document.createElement("style");
    style.id = "geo-connect-block";
    style.textContent = all.join(",") + "{display:none!important;visibility:hidden!important;height:0!important;max-height:0!important;overflow:hidden!important;pointer-events:none!important}";
    (document.documentElement || document.head).appendChild(style);
  }
  // Lightweight MutationObserver to re-hide dynamically inserted ads
  if (cfg.ads || cfg.trackers) {
    const hide = (root: ParentNode) => {
      const sel = (cfg.ads ? AD_SELECTORS : []).concat(cfg.trackers ? TRACKER_SELECTORS : []).join(",");
      if (!sel) return;
      try {
        root.querySelectorAll?.(sel).forEach((el) => {
          (el as HTMLElement).style.setProperty("display", "none", "important");
        });
      } catch (_) {}
    };
    const obs = new MutationObserver((muts) => {
      for (const m of muts) {
        m.addedNodes.forEach((n) => {
          if (n.nodeType === 1) hide(n as ParentNode);
        });
      }
    });
    if (document.documentElement) {
      obs.observe(document.documentElement, { childList: true, subtree: true });
      hide(document);
    }
  }
}
