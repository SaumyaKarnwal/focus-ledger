import type { Plugin } from "vite";
import { PRODUCT_NAME } from "./src/productName.ts";

/** The colors of the installed app's splash screen and status bar, from the theme. */
const BACKGROUND = "#f4f1ea";
const THEME = "#5e4459";

export function webManifest(): Record<string, unknown> {
  return {
    name: PRODUCT_NAME,
    short_name: PRODUCT_NAME,
    start_url: "/",
    scope: "/",
    display: "standalone",
    background_color: BACKGROUND,
    theme_color: THEME,
    icons: [
      { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png" },
      { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png" },
      {
        src: "/icons/icon-maskable-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "maskable",
      },
    ],
  };
}

/** Writes manifest.json into the build, and serves it in the dev server. */
export function webManifestFile(): Plugin {
  const text = JSON.stringify(webManifest(), null, 2);
  return {
    name: "web-manifest",
    configureServer(server) {
      server.middlewares.use("/manifest.json", (_request, response) => {
        response.setHeader("Content-Type", "application/json");
        response.end(text);
      });
    },
    generateBundle() {
      this.emitFile({ type: "asset", fileName: "manifest.json", source: text });
    },
  };
}
