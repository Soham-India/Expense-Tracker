import { expect, test } from "@playwright/test";

test.describe("Expense Tracker end-to-end flows", () => {
  test("register -> create account & actual entry -> Ideal month -> Settings CSV export -> Delete account", async ({
    page,
  }) => {
    const email = `e2e-${Date.now()}@expensetracker.local`;
    const password = "Password123!";

    // Unauthenticated users are redirected to /login
    await page.goto("/");
    await expect(page).toHaveURL(/\/login/);

    // Invalid login shows clear validation feedback
    await page.getByLabel(/Email/i).fill("not-an-email");
    await page.getByLabel(/Password/i).fill(password);
    await page.getByRole("button", { name: /Log in/i }).click();
    await expect(page.getByText(/valid email/i)).toBeVisible();

    // Navigate to registration and create an isolated E2E user
    await page.getByRole("link", { name: /Create an account/i }).click();
    await expect(page).toHaveURL(/\/register/);
    await page.getByLabel(/Display name/i).fill("Playwright User");
    await page.getByLabel(/Email/i).fill(email);
    await page.getByLabel(/Password/i).fill(password);
    await page.getByRole("button", { name: /Create account/i }).click();

    // Dashboard renders for the newly registered user
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByText(/Playwright User/i).first()).toBeVisible();

    // Actual: create an account and verify it renders
    await page.getByRole("link", { name: /^Actual$/i }).first().click();
    await expect(page).toHaveURL(/\/actual/);
    await page.getByRole("button", { name: /Add account/i }).click();
    const acctDialog = page.getByRole("dialog");
    await acctDialog.getByLabel(/Name/i).fill("E2E Bank");
    await acctDialog.getByLabel(/Starting balance/i).fill("2500");
    await acctDialog.getByRole("button", { name: /Create account/i }).click();
    await expect(
      page.getByRole("region", { name: "Accounts" }).getByText("E2E Bank"),
    ).toBeVisible();

    // Ideal: start the month and verify starting incoming renders
    await page.getByRole("link", { name: /^Ideal$/i }).first().click();
    await expect(page).toHaveURL(/\/ideal/);
    await page.getByRole("button", { name: /Start/i }).first().click();
    const startDialog = page.getByRole("dialog");
    await startDialog.getByLabel(/Starting incoming/i).fill("10000");
    await startDialog.getByRole("button", { name: /Start month/i }).click();
    await expect(page.getByText(/10,000\.00/).first()).toBeVisible();

    // Settings: verify Data & Account export CSV + permanent account deletion
    await page.getByRole("link", { name: /^Settings$/i }).first().click();
    await expect(page).toHaveURL(/\/settings/);
    await expect(
      page.getByRole("region", { name: /Data and account/i }).getByText(email),
    ).toBeVisible();

    const downloadPromise = page.waitForEvent("download");
    await page.getByRole("button", { name: /Export CSV/i }).click();
    const download = await downloadPromise;
    expect(download.suggestedFilename()).toBe("expense-tracker-export.csv");

    await page.getByRole("button", { name: /Delete account/i }).click();
    const deleteDialog = page.getByRole("dialog");
    await deleteDialog.getByLabel(/Type "DELETE"/i).fill("DELETE");
    await deleteDialog.getByRole("button", { name: /Permanently delete/i }).click();
    await expect(page).toHaveURL(/\/login/);
  });

  test("a second tab cannot overwrite an edit it has not seen", async ({ page, context }) => {
    const email = `e2e-tabs-${Date.now()}@expensetracker.local`;
    await page.goto("/register");
    await page.getByLabel(/Display name/i).fill("Two Tabs");
    await page.getByLabel(/Email/i).fill(email);
    await page.getByLabel(/Password/i).fill("Password123!");
    await page.getByRole("button", { name: /Create account/i }).click();
    await expect(page).toHaveURL(/\/$/);

    await page.goto("/actual");
    await page.getByRole("button", { name: /Add account/i }).click();
    await page.getByRole("dialog").getByLabel(/Name/i).fill("Shared");
    await page.getByRole("dialog").getByRole("button", { name: /Create account/i }).click();
    const accounts = page.getByRole("region", { name: "Accounts" });
    await expect(accounts.getByText("Shared")).toBeVisible();

    const second = await context.newPage();
    await second.goto("/actual");
    for (const tab of [page, second]) {
      await tab.getByRole("region", { name: "Accounts" }).getByRole("button", { name: "Edit" }).click();
    }

    await page.getByRole("dialog").getByLabel(/Name/i).fill("First edit");
    await page.getByRole("dialog").getByRole("button", { name: /Save/i }).click();
    await expect(accounts.getByText("First edit")).toBeVisible();

    await second.getByRole("dialog").getByLabel(/Name/i).fill("Second edit");
    await second.getByRole("dialog").getByRole("button", { name: /Save/i }).click();
    await expect(second.getByText(/was modified by another request/i).first()).toBeVisible();

    await page.reload();
    await expect(accounts.getByText("First edit")).toBeVisible();
  });
});
