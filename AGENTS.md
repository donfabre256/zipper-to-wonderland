<!-- LOVABLE:BEGIN -->
> [!IMPORTANT]
> This project is connected to [Lovable](https://lovable.dev). Avoid rewriting
> published git history — force pushing, or rebasing/amending/squashing commits
> that are already pushed — as it rewrites history on Lovable's side and the
> user will likely lose their project history.
>
> Commits you push to the connected branch sync back to Lovable and show up in
> the editor, so keep the branch in a working state.
<!-- LOVABLE:END -->

- Photo zipper skins separate fabric from extracted transparent puller/teeth sprites, rendered by the shared Canvas interaction so the original photo hardware moves without a baked-in duplicate.
- Screenshot skin packs use WebP fabric, separate transparent WebP hardware, and small lazy-loaded previews; only the selected full-resolution skin loads to keep Android downloads and memory bounded.
- Pointer tracking and release thresholds live in the tested zipper-motion module; dragging follows pointer coordinates directly while easing applies only after release.
- Skin access rules live in the tested skin-access module; localStorage rewards are intentionally a client-side simulation, not trusted production ad verification.
- Android is a separate Java WebView shell loading the published HTTPS app, with an explicitly opt-in foreground overlay service; never bundle TanStack SSR output as static Android assets.
