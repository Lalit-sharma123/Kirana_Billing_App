# KiranaHub: Smart Billing & POS for Kirana Stores

KiranaHub is an Android app for Indian Kirana (grocery) stores. Shopkeepers use it to bill customers, scan barcodes, sell loose items by weight, take Cash/UPI/Card/Khata payments, track stock and see their sales. The **Platform Admin** (the owner of KiranaHub) uses the same app to manage every store that subscribes.

It works in two modes:
- **Phone-only (default):** everything is stored on the phone in a local database (Room/SQLite). No internet or setup needed, which is ideal for trying the app.
- **Real-time cloud (Firebase):** after a one-time setup ([see below](#real-time-cloud-sync-firebase-setup)), each store's phones sync live, shopkeepers can sign in on any phone, and the admin console shows every store as it happens.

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
>
> Once Firebase is set up, the default admin login is switched off. The admin signs in with the account you create in Firebase (see setup step 5).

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
  - **UPI QR:** shows a **real, scannable UPI QR for the exact bill amount**. The customer scans it with GPay, PhonePe, Paytm or BHIM and the amount fills in automatically.
    - The cashier must tick **"I have received ₹X"** before the bill can be completed. Confirm only after you see the money in your UPI app or bank SMS.
    - The UPI reference (UTR) is optional but must be **12 digits**. A UTR already used for another bill is rejected, which blocks the "old payment screenshot" trick.
    - A plain UPI QR can't tell the app automatically that money arrived. That needs a payment gateway (e.g. Razorpay) with a merchant account.
  - **Card:** with an optional approval code.
  - **Khata (credit):** shows the customer's current due and their new due after this bill.
  - **Split:** any mix of Cash, UPI, Card and Khata. A QR is shown for the UPI part.
- The checkout button is disabled while a bill is saving, so a double tap can't create two bills.
- **Receipts:** a digital receipt with a verification QR, a PDF, and sharing via WhatsApp/SMS. If part of a bill went on Khata, the receipt shows a **UPI QR for the pending amount**.

### Store management
- Products and categories, CSV import, and a starter Kirana catalog.
- **Barcode generation & labels:**
  - Products without a barcode (loose dal, home-made namkeen, repacked items) get a valid **EAN-13** code with one tap, either for a single product or "Barcodes for all".
  - Codes use the GS1 **"20" in-store range**, so they never clash with manufacturer barcodes.
  - **Print labels:** A4 PDF sheets, 24 labels per page, with store name, product, price/unit, bars and digits. Print them or share to WhatsApp/a print shop, stick them on packs or shelves, and scan them at billing like any other barcode (loose items open the weight entry).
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

### Real-time sync (when Firebase is set up)
- **Every phone of a store stays in step:** bills, stock, products, customers, khata, staff and settings appear on the other phones within a second or two.
- **Works offline:** billing never waits for the internet. Changes are saved on the phone and sent automatically when the connection returns. Home shows **● Live**, **● Offline – will sync** or **● Local only**.
- **Simultaneous sales are both counted:** if two counters sell the same rice at the same moment, stock goes down by both amounts. Khata balances work the same way.
- **Bill numbers never clash:** each phone has its own short code in the bill number, e.g. `RK-K7Q-0012`.
- **Admin changes are live:** suspension, plan approvals and extensions reach the shop immediately. A shopkeeper can't change their own plan or dates, even with a modified app; the server's security rules block it.
- **Staff:** a deactivated staff member is signed out on their phone straight away.
- **Existing stores:** a store created before Firebase was set up stays on its phone until the owner taps **More → Cloud sync → Move store to cloud**. After that, set a cloud PIN for each staff member (**Staff & roles → tap the person**).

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

## Real-time cloud sync: Firebase setup

This is a one-time setup, takes about 15 minutes, and Firebase's free plan is enough to start. Until you do it, the app keeps working in phone-only mode.

1. **Create the project:** go to <https://console.firebase.google.com> → **Add project** (e.g. `kiranahub`). Google Analytics is optional.
2. **Add the Android app:** **Project settings → Your apps → Android**. For the package name enter `com.aistudio.kiranahub.rxmzpk` (it must match exactly). Download **`google-services.json`** and put it in the **`app/`** folder of this project.
3. **Turn on sign-in:** **Build → Authentication → Get started → Email/Password → Enable**. The app turns mobile numbers into logins automatically; shopkeepers never see an email.
4. **Create the database and upload the security rules:** **Build → Firestore Database → Create database** (pick region `asia-south1` (Mumbai), production mode). Then, from the project folder:
   ```bash
   npx firebase-tools@13 login
   npx firebase-tools@13 use --add            # choose your new project
   npx firebase-tools@13 deploy --only firestore
   ```
   This uploads `firestore.rules` (who can read and change what) and `firestore.indexes.json`.
5. **Create your admin account:**
   - **Authentication → Users → Add user**. Email: `<your 10-digit mobile>@users.kiranahub.app`. Password: `kh#` followed by the password you want to type in the app (e.g. `kh#MyStrongPass1`). The app adds `kh#` itself.
   - Copy the new user's **User UID**.
   - **Firestore → Start collection** `platformAdmins` → Document ID = that UID → add any field (e.g. `name` = `Owner`) → Save.
6. **Rebuild and install:** `./gradlew installDebug` (or **Run ▶** in Android Studio). Sign in on the login screen as **Platform admin** with your mobile number and password. The console shows **● Live**.

From now on, a shopkeeper who **registers** gets a cloud store automatically and can sign in on any phone.

**Keep the data safe:**
- `google-services.json` isn't a password, but keep the project private.
- Never change `firestore.rules` without running the rules tests (below).

**Limits:**
- **Admin "Reset owner password":** not available for cloud stores. Passwords live in Firebase, and resetting them needs a server function (Firebase's paid "Blaze" plan). Owners can change their own password from **More → Change password**.
- **Large stores:** each phone keeps the store's full history, which is fine for a Kirana store's volume (thousands of bills).

### Test the cloud on your computer (no Firebase project needed)

The Firebase **Emulator Suite** runs Auth and Firestore locally, with the real security rules:

```bash
# Terminal 1: local Firebase (Auth on port 9099, Firestore on 8080, web UI on http://localhost:4000)
npx firebase-tools@13 emulators:start --only auth,firestore --project demo-kiranahub

# Terminal 2: build the app pointed at it (10.0.2.2 = your computer, seen from the Android emulator)
FIREBASE_EMULATOR_HOST=10.0.2.2 ./gradlew installDebug
```

Register a store, open **http://localhost:4000 → Firestore** and watch the data arrive live. To try the admin console, add a user and a `platformAdmins` document in the emulator UI as in step 5.

> Build without `FIREBASE_EMULATOR_HOST` before giving the APK to anyone. An emulator build only talks to your computer.

**Automated checks:**
```bash
# Security rules: 38 allow/deny checks (owner, cashier, stranger, admin, suspension...)
cd firebase-tests && npm install
npx firebase-tools@13 emulators:exec --only firestore --project demo-kiranahub --config ../firebase.json "node rules.test.mjs ../firestore.rules"

# Real Firebase SDK end-to-end on a running Android emulator (needs the Firestore + Auth emulators running)
FIREBASE_EMULATOR_HOST=10.0.2.2 ./gradlew connectedDebugAndroidTest
```

---

## A quick test walkthrough

1. **Admin:** sign in as Platform admin (`9999999999` / `Admin@123`) → **Account** → change the password → **Sign out**.
2. **Shopkeeper:** on the login screen tap **Open demo stores**. You land on the **Home dashboard**.
3. **Set UPI:** **More → Store profile & receipts → Store UPI ID**. Enter your real UPI ID (e.g. `yourname@okaxis`) and save.
4. **Make a bill:** **Billing** tab → add items (try a loose item like dal at 500 g) → **Collect Payment**.
   - **Cash:** tap ₹500 and see the change to return.
   - **UPI QR:** scan the QR on the emulator screen with your phone's UPI app. The exact amount is pre-filled. *(Don't complete the payment unless you want to send yourself the money.)*
5. **Barcodes:** **Products** → **Barcodes for N** (gives every product without a barcode its own) → tap the printer icon on a product → **Print / share**. Scan the label on screen from the **Billing** tab.
6. **Dashboard:** go back to **Home**, switch the date filter, tap bars in the chart, and look at the date-wise table.
7. **Plan request:** **More → Subscription & plan → Request Pro**. Sign out, sign in as admin, and **Approve** it on the Overview tab.
8. **Admin powers:** in **Stores**, open the demo store and try *Extend*, *Suspend* (then sign in as the shopkeeper to see the lock screen) and *Reset owner password*.

---

## Project structure

```
app/src/main/java/com/example/
├── MainActivity.kt              App entry point
├── data/
│   ├── cloud/                   Firebase connection, real-time sync engine, entity <-> cloud mapping
│   ├── local/                   Room database: entities, DAO, migrations (DB version 3)
│   ├── repository/              All business rules (billing, plans, admin, security)
│   └── session/                 Who is signed in (store user or platform admin)
├── domain/                      Pricing, roles/permissions, subscription rules, sales analytics
├── ui/
│   ├── KiranaApp.kt             Routes admin → console, shopkeeper → store app
│   ├── admin/                   Platform Admin console
│   ├── screens/                 Store screens (Home dashboard, POS, products, stock, reports…)
│   ├── components/              Shared UI: checkout, charts, cards, dialogs
│   └── theme/                   Colours, fonts, shapes
└── util/                        QR + UPI links, barcodes & label sheets, PDF receipts, CSV export
firestore.rules                  Cloud security rules (who can read/change what)
firestore.indexes.json           Cloud index for "which stores am I in" at sign-in
firebase.json                    Firebase CLI / emulator settings
firebase-tests/                  Automated security-rules tests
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
| Home shows "● Local only" after Firebase setup | Check that `app/google-services.json` exists and you rebuilt. Existing stores need **More → Move store to cloud**. |
| "This account is not a platform admin" | The `platformAdmins` document ID must be exactly the user's UID (setup step 5). |
| Changes don't reach the other phone | Both phones need internet. Check the store isn't suspended and the staff member is active. |
| `adb devices` shows nothing | Start the emulator first, or re-plug the phone and accept the USB debugging prompt. |









