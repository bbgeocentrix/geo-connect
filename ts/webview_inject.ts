// Hides "get the app" banners only; never touches login or form elements.
const selectors = [
  "#mobile_interstitial", ".smart-app-banner", ".app-banner", "[id*='app-banner']",
  "a[href*='play.google.com/store']", "a[href*='apps.apple.com']", "a[href*='itunes.apple.com']",
];
const w = window as Window & { __geo?: boolean };
if (!w.__geo) {
  w.__geo = true;
  const style = document.createElement("style");
  style.textContent = selectors.join(",") + "{display:none!important}";
  document.documentElement.appendChild(style);
}
