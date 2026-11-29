import { existsSync } from "node:fs";
import { expect, test } from "vitest";
import { PRODUCT_NAME } from "./src/productName.ts";
import { webManifest } from "./webManifest.ts";

test("webManifest_usesTheProductNameAndOpensStandalone", () => {
  const manifest = webManifest();

  expect(manifest.name).toBe(PRODUCT_NAME);
  expect(manifest.display).toBe("standalone");
});

test("webManifest_everyIconFileExists", () => {
  const icons = webManifest().icons as { src: string }[];

  expect(icons.length).toBeGreaterThan(0);
  icons.forEach((icon) => expect(existsSync(`public${icon.src}`)).toBe(true));
});
