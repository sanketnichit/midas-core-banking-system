"""Exercise the real local browser UI and save screenshots without credentials."""
from pathlib import Path
import uuid

from playwright.sync_api import sync_playwright, expect
from smoke_test import BASE, TOKEN, call


def connect(page, role, token):
    page.goto(BASE + "/dashboard.html")
    page.locator("#role").select_option(role)
    page.locator("#token").fill(token)
    page.locator("#connect button").click()
    expect(page.locator("#session")).to_have_text(role)
    expect(page.locator("#workspace")).to_be_visible()


def main():
    output = Path("target/screenshots")
    output.mkdir(parents=True, exist_ok=True)
    sender = call("/api/accounts", 201, method="POST", body={
        "name": "Demo Customer", "email": f"{uuid.uuid4()}@example.com", "balance": 500
    })["id"]
    recipient = call("/api/accounts", 201, method="POST", body={
        "name": "Demo Recipient", "email": f"{uuid.uuid4()}@example.com", "balance": 100
    })["id"]
    credential = call(f"/api/operator/credentials/accounts/{sender}", 201, method="POST")
    try:
        with sync_playwright() as p:
            browser = p.chromium.launch()
            page = browser.new_page(viewport={"width": 1366, "height": 1000}, device_scale_factor=1)
            errors = []
            page.on("pageerror", lambda error: errors.append(str(error)))
            connect(page, "customer", credential["token"])
            expect(page.locator("#account-name")).to_have_text("Demo Customer")
            page.locator("#recipient").fill(str(recipient))
            page.locator("#amount").fill("25.00")
            page.locator("#transfer button[type=submit], #transfer button:not([type])").first.click()
            expect(page.locator("#notice")).to_contain_text("confirmed", timeout=15000)
            expect(page.locator("#transactions")).to_contain_text("TRANSFER")
            page.screenshot(path=str(output / "customer-dashboard.png"), full_page=True)
            page.locator("#logout").click()
            connect(page, "operator", TOKEN)
            page.locator("#lookup-id").fill(str(recipient))
            page.locator("#lookup button").click()
            expect(page.locator("#account-name")).to_have_text("Demo Recipient")
            expect(page.locator("#reconciliation")).to_have_text("MATCH")
            expect(page.locator("#transactions")).to_contain_text("TRANSFER")
            expect(page.locator("#issued")).to_have_text("")
            page.locator("#cash-amount").fill("15.00")
            page.locator("#cash button:not([type])").click()
            expect(page.locator("#notice")).to_contain_text("Cash operation confirmed")
            expect(page.locator("#transactions")).to_contain_text("DEPOSIT")
            expect(page.locator("#reconciliation")).to_have_text("MATCH")
            page.screenshot(path=str(output / "operator-dashboard.png"), full_page=True)
            assert not errors, "Browser runtime errors: " + "; ".join(errors)
            browser.close()
    finally:
        call("/api/operator/credentials/" + credential["id"], 204, method="DELETE")
    print("Browser checks passed; synthetic-data screenshots saved.")


if __name__ == "__main__":
    main()
