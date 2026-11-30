# KiranaHub: Smart Billing & POS for Kirana Stores

KiranaHub is an Android app for Indian Kirana (grocery) stores. Shopkeepers use it to bill customers, scan barcodes, sell loose items by weight, take Cash/UPI/Card/Khata payments, track stock and see their sales. The **Platform Admin** (the owner of KiranaHub) uses the same app to manage every store that subscribes.

Everything runs on the device in a local database (Room/SQLite). No server or internet connection is needed to test it.

---

## Who uses it

| Role | Who | How they sign in | What they see |
|---|---|---|---|
| **Platform Admin** | You, the owner of KiranaHub | Login screen → **Platform admin** | Admin console: all stores, revenue, plans, approvals, activity |
| **Store Owner** | The shopkeeper | Login screen → **Store owner / staff** | Full store: dashboard, billing, products, stock, staff, settings, plan |
| **Manager** | Store staff | Same as owner | Everything except staff, settings and subscription |
| **Cashier** | Counter staff | Same as owner | Billing, product list, customers |
| **Inventory Manager** | Store staff | Same as owner | Dashboard, products, stock, purchase prices |

### Logins for testing

| Account | Mobile | Password |
|---|---|---|
| Platform Admin (created on first launch) | `9999999999` | `Admin@123` |
| Demo store owner (tap **Open demo stores** on the login screen) | `9876543210` | `1234` |

> The admin console warns you until you change the default admin password (**Account → Change password**). Do this before giving the app to anyone.

---

## Features

### Shopkeeper dashboard (Home)
- **Date filter:** Today, Yesterday, 7 days, 30 days, This month, Last month, or **pick any date range** (up to 92 days) from a calendar.
- **Charts:** date-wise bar chart (hour-wise for a single day) that switches between **Sales**, **Customers** and **Bills**. Tap a bar to see that day's sales, bills and customers.
- **Totals for the selected period:**
  - sales, bills and average bill
  - **customers served**, regular customers and new customers added
  - estimated profit and margin
- **Comparison:** each total is compared with the previous period of the same length (▲ / ▼ %).
- **Date-wise summary table:** Date, Bills, Customers and Sales for each day, with a total row.
- **Payment mix:** how much came in by Cash, UPI, Card and Khata. Cash is shown after change was returned.
- **Other sections:** top products, low-stock alerts, offline bills waiting to sync, and recent bills.

### Billing (POS) & checkout
- Barcode scanning with the camera, product search, and loose items sold by weight or volume (e.g. 250 g dal, 500 ml oil).
- Item and bill discounts, GST, and a customer picker for Khata.
- **Full-screen checkout** with large payment tiles:
  - **Cash:** type the amount received or tap a quick note (Exact, ₹50, ₹100, ₹500, ₹2000…). It shows **"Return to customer ₹X"** in large text, or "Still to collect".
  - **UPI QR:** shows a **real, scannable UPI QR for the exact bill amount**. The customer scans it with GPay, PhonePe, Paytm or BHIM and the amount fills in automatically. You can type the UPI reference (UTR) for your records.
  - **Card:** with an optional approval code.
  - **Khata (credit):** shows the customer's current due and their new due after this bill.
  - **Split:** any mix of Cash, UPI, Card and Khata. A QR is shown for the UPI part.
- The checkout button is disabled while a bill is saving, so a double tap can't create two bills.
- **Receipts:** a digital receipt with a verification QR, a PDF, and sharing via WhatsApp/SMS. If part of a bill went on Khata, the receipt shows a **UPI QR for the pending amount**.

### Store management
- Products and categories, CSV import, and a starter Kirana catalog.
- Stock adjustments with reasons (purchase, damage, expiry, return…) and full history.
- Customers & Khata ledger with payment collection.
- Bill history, void/refund (stock is restored automatically), and offline billing with sync.
- **Sales reports:** daily chart, payment mix, top products, estimated profit and **CSV export** (opens in Excel or Sheets).
- **Staff & roles:** add staff, change a role, or switch off someone's login. Plan limits are shown.
- **Store profile:** GSTIN, bill prefix, receipt footer, hours, public catalog, and **Store UPI ID**.
- **Subscription:** current plan, period end date, product and staff usage meters, and requests to upgrade or renew.
- Change password, dark theme, and switching between stores if you own more than one.

### Platform Admin console
- **Overview:** monthly recurring revenue, paying/trial/expiring/expired/suspended stores, total sales, **plan requests waiting for approval**, stores that need attention, and top stores.
- **Stores:** search and filter all shops. Each store's page lets you:
  - change its plan or **extend** its subscription
  - **suspend** or re-activate it
  - cancel its subscription
  - **reset the owner's password**
  - call the owner
  - see the store's activity log

  **Onboard store** creates a shop and the owner's login yourself.
- **Plans:** edit prices, staff limit, product limit and features, or hide a plan.
- **Activity:** searchable log of every important action across the platform.
- **Account:** profile, password, dark theme.

### Business rules
- A store owner **requests** a plan. It only activates when the admin **approves** it (after payment).
- Plan limits on staff and products are enforced.
- When a subscription ends, billing pauses. Paid plans get a 3-day grace period. Data and reports stay available. A suspended store sees a lock screen.
- Passwords are stored with salted PBKDF2 hashing. Login errors don't reveal which numbers are registered.
- Every store's data is kept separate (multi-tenant isolation, covered by tests).

---

## How to run it on your computer

You need:
- **Android Studio** (latest stable). It includes the Android SDK and an emulator.
- **JDK 17 or newer.** Android Studio's built-in JDK works.

The project is already set up for this machine: `local.properties` points to `~/android-sdk`, and `debug.keystore` is in the project folder. Both files are git-ignored, so they stay on your computer only.

### Option A: Android Studio (easiest)

1. Open Android Studio → **File → Open** → choose the `Kirana_Billing_App` folder.
2. Wait for **Gradle sync** to finish (bottom status bar).
3. Pick a device in the toolbar:
   - **Emulator:** choose `dr_test` (already created on this machine), or create one in **Device Manager** (any phone with Android 7.0+).
   - **Your phone:** turn on *Developer options → USB debugging*, then connect it with a USB cable.
4. Press **Run ▶** (Shift+F10). The app installs and opens on the device.

### Option B: Command line

```bash
cd ~/Kirana_Billing_App

# 1. Start the emulator (leave this terminal open)
~/android-sdk/emulator/emulator -avd dr_test

# 2. In a second terminal, check the device is connected
~/android-sdk/platform-tools/adb devices

# 3. Install and launch the app
./gradlew installDebug
~/android-sdk/platform-tools/adb shell am start -n com.aistudio.kiranahub.rxmzpk/com.example.MainActivity
```

> `installDebug` builds a temporary debug version and installs it straight onto the emulator or phone. You don't need to copy or share any APK file.

### Run the automated tests

```bash
./gradlew testDebugUnitTest
```

The tests cover pricing, roles, store isolation, the admin rules, plan requests, subscription expiry, the UPI QR (generated *and* decoded back), the cash suggestions and the date-wise dashboard maths. The database tests use Robolectric with Android SDK 36, which needs **Java 21**. In Android Studio, set *Settings → Build Tools → Gradle → Gradle JDK* to a JDK 21 (Android Studio's bundled `jbr-21` works).

---

## A quick test walkthrough

1. **Admin:** sign in as Platform admin (`9999999999` / `Admin@123`) → **Account** → change the password → **Sign out**.
2. **Shopkeeper:** on the login screen tap **Open demo stores**. You land on the **Home dashboard**.
3. **Set UPI:** **More → Store profile & receipts → Store UPI ID**. Enter your real UPI ID (e.g. `yourname@okaxis`) and save.
4. **Make a bill:** **Billing** tab → add items (try a loose item like dal at 500 g) → **Collect Payment**.
   - **Cash:** tap ₹500 and see the change to return.
   - **UPI QR:** scan the QR on the emulator screen with your phone's UPI app. The exact amount is pre-filled. *(Don't complete the payment unless you want to send yourself the money.)*
5. **Dashboard:** go back to **Home**, switch the date filter, tap bars in the chart, and look at the date-wise table.
6. **Plan request:** **More → Subscription & plan → Request Pro**. Sign out, sign in as admin, and **Approve** it on the Overview tab.
7. **Admin powers:** in **Stores**, open the demo store and try *Extend*, *Suspend* (then sign in as the shopkeeper to see the lock screen) and *Reset owner password*.

---

## Project structure

```
app/src/main/java/com/example/
├── MainActivity.kt              App entry point
├── data/
│   ├── local/                   Room database: entities, DAO, migrations (DB version 2)
│   ├── repository/              All business rules (billing, plans, admin, security)
│   └── session/                 Who is signed in (store user or platform admin)
├── domain/                      Pricing, roles/permissions, subscription rules, sales analytics
├── ui/
│   ├── KiranaApp.kt             Routes admin → console, shopkeeper → store app
│   ├── admin/                   Platform Admin console
│   ├── screens/                 Store screens (Home dashboard, POS, products, stock, reports…)
│   ├── components/              Shared UI: checkout, charts, cards, dialogs
│   └── theme/                   Colours, fonts, shapes
└── util/                        QR + UPI links, PDF receipts, CSV export, date formatting
```

---

## Troubleshooting

| Problem | Fix |
|---|---|
| `SDK location not found` | Create `local.properties` in the project folder with `sdk.dir=/home/<you>/android-sdk` (Android Studio does this automatically). |
| `Keystore file ... debug.keystore not found` | `cp ~/.android/debug.keystore ./debug.keystore` |
| Robolectric tests fail with *"requires Java 21"* | Run the tests with JDK 21 (see *Run the automated tests*). |
| UPI tile says "Set up UPI" | Add the store UPI ID in **More → Store profile & receipts**. An owner or manager can also enter it right in the checkout. |
| Forgot the admin password | Uninstall the app or clear its data (`adb shell pm clear com.aistudio.kiranahub.rxmzpk`). **This deletes all local data.** |
| `adb devices` shows nothing | Start the emulator first, or re-plug the phone and accept the USB debugging prompt. |
