import { test, expect, type Page } from "@playwright/test";

async function signIn(page: Page, role: "Engineer" | "Reviewer") {
  await page.goto("/");
  await page.getByRole("button", { name: role, exact: true }).click();
  await page
    .getByLabel("Password")
    .fill(process.env[role.toUpperCase() + "_PASSWORD"]!);
  await page.getByRole("button", { name: "Sign in" }).click();
  await expect(page.getByText("Connected", { exact: true })).toBeVisible();
}
async function approve(page: Page, stage: string) {
  await expect(
    page.getByRole("heading", { name: stage + " review" }),
  ).toBeVisible();
  await page.getByLabel("Decision reason").fill("Inspected replay draft");
  await page.getByLabel("Decision", { exact: true }).selectOption("approve");
  await page.getByRole("button", { name: "Record decision" }).click();
  await expect(
    page.getByRole("heading", { name: stage + " review" }),
  ).toHaveCount(0);
}

test("engineer and reviewer progress through clarification, revision and rollback", async ({
  page,
  browser,
}) => {
  const errors: string[] = [];
  const reviewer = await browser.newPage();
  for (const tab of [page, reviewer])
    tab.on("pageerror", (e) => errors.push(e.message));
  await signIn(page, "Engineer");
  await page.getByText("New workflow").click();
  await page
    .getByLabel("Requirement", { exact: true })
    .fill("Make links enterprise ready");
  await page.getByText("Start workflow").click();
  await page
    .getByLabel("Clarification", { exact: true })
    .fill("Return 410 on expiration for cached links");
  await page.getByText("Submit clarification").click();
  await expect(
    page.getByText("Architecture review", { exact: true }),
  ).toBeVisible();
  await expect(page.getByText("Record decision")).toHaveCount(0);
  await expect(page.locator(".stage")).toHaveCount(10);
  await page.locator(".stage").filter({ hasText: "Risk" }).click();
  await expect(page.locator(".inspector h2")).toHaveText("Risk");
  await signIn(reviewer, "Reviewer");
  await reviewer.getByRole("button", { name: /Inbox/ }).click();
  await expect(reviewer.getByText("New workflow")).toHaveCount(0);
  await approve(reviewer, "Architecture");
  await expect(page.getByText("Summary review", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Plans", exact: true }).click();
  await page.getByLabel("Changed stage").selectOption("TESTS");
  await page.getByLabel("Revised instruction").fill("Test cold and warm reads");
  await page.getByLabel("Require implementation first").check();
  await page
    .getByLabel("Change reason")
    .fill("Verify the implementation draft");
  await page.getByText("Create revision").click();
  await expect(page.locator(".meta")).toContainText("Plan v3");
  await approve(reviewer, "Architecture");
  await expect(page.getByText("Summary review", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Plans", exact: true }).click();
  await expect(page.getByText("Tests · Changed")).toBeVisible();
  await page
    .getByLabel("Rollback reason")
    .fill("Restore the first approved architecture");
  await page.getByText("Restore v2", { exact: true }).click();
  await expect(page.locator(".meta")).toContainText("Plan v4");
  await approve(reviewer, "Architecture");
  await approve(reviewer, "Summary");
  await expect(page.locator(".meta")).toContainText("Draft approved");
  await page.getByRole("button", { name: "Activity" }).click();
  await expect(page.getByText(/REUSED 2/).first()).toBeVisible();
  await page.getByRole("button", { name: "Graph", exact: true }).click();
  await page.waitForTimeout(500);
  await page.screenshot({
    path: "../.local/dashboard-desktop.png",
    fullPage: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.waitForTimeout(500);
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
    .toBeLessThanOrEqual(390);
  await expect
    .poll(() =>
      page.locator(".canvas").evaluate((canvas) => {
        const box = canvas.getBoundingClientRect();
        return Array.from(canvas.querySelectorAll(".stage")).filter((node) => {
          const r = node.getBoundingClientRect();
          return (
            r.left >= box.left &&
            r.right <= box.right &&
            r.top >= box.top &&
            r.bottom <= box.bottom
          );
        }).length;
      }),
    )
    .toBe(10);
  await page.screenshot({
    path: "../.local/dashboard-mobile.png",
    fullPage: true,
  });
  await reviewer.close();
  expect(errors).toEqual([]);
});
