// Runs KiranaHub firestore.rules in the Firestore emulator and checks who may do what.
// Usage (from this folder):  npm install  &&  npx firebase-tools@13 emulators:exec --only firestore \
//   --project demo-kiranahub --config ../firebase.json "node rules.test.mjs ../firestore.rules"
import { initializeTestEnvironment, assertSucceeds, assertFails } from '@firebase/rules-unit-testing';
import { doc, setDoc, getDoc, updateDoc, collection, collectionGroup, query, where, getDocs, increment } from 'firebase/firestore';
import { readFileSync } from 'node:fs';

const rulesPath = process.argv[2] ?? '../firestore.rules';
const env = await initializeTestEnvironment({
  projectId: 'demo-kiranahub',
  firestore: { rules: readFileSync(rulesPath, 'utf8'), host: '127.0.0.1', port: 8080 },
});

let passed = 0, failed = 0;
async function check(name, fn) {
  try { await fn(); passed++; console.log('  ok   ' + name); }
  catch (e) { failed++; console.log('  FAIL ' + name + ' -> ' + (e.message || e)); }
}

const now = Date.now();
const DAY = 86400000;
const trialTenant = (uid) => ({
  id: 't1', name: 'Sharma Kirana', ownerAuthUid: uid, subscriptionPlanId: 'plan_trial', subscriptionStatus: 'TRIAL',
  isSuspended: false, currentPeriodEndsAt: now + 14 * DAY, trialEndsAt: now + 14 * DAY, upiId: '',
});

const owner = env.authenticatedContext('ownerUid').firestore();
const cashier = env.authenticatedContext('cashierUid').firestore();
const stranger = env.authenticatedContext('strangerUid').firestore();
const admin = env.authenticatedContext('adminUid').firestore();

await env.withSecurityRulesDisabled(async (ctx) => {
  await setDoc(doc(ctx.firestore(), 'platformAdmins/adminUid'), { fullName: 'Admin' });
});

console.log('Store registration');
await check('owner cannot self-create a paid plan', () =>
  assertFails(setDoc(doc(owner, 'tenants/t1'), { ...trialTenant('ownerUid'), subscriptionPlanId: 'plan_pro' })));
await check('owner cannot give themselves a long trial', () =>
  assertFails(setDoc(doc(owner, 'tenants/t1'), { ...trialTenant('ownerUid'), currentPeriodEndsAt: now + 400 * DAY })));
await check('owner creates trial store', () => assertSucceeds(setDoc(doc(owner, 'tenants/t1'), trialTenant('ownerUid'))));
await check('stranger cannot claim ownership membership', () =>
  assertFails(setDoc(doc(stranger, 'tenants/t1/members/strangerUid'), { authUid: 'strangerUid', role: 'OWNER', isActive: true, tenantId: 't1' })));
await check('owner adds own OWNER membership', () =>
  assertSucceeds(setDoc(doc(owner, 'tenants/t1/members/ownerUid'), { authUid: 'ownerUid', role: 'OWNER', isActive: true, tenantId: 't1', membershipId: 'm1' })));
await check('owner adds a cashier', () =>
  assertSucceeds(setDoc(doc(owner, 'tenants/t1/members/cashierUid'), { authUid: 'cashierUid', role: 'CASHIER', isActive: true, tenantId: 't1', membershipId: 'm2' })));
await check('owner cannot add a second owner', () =>
  assertFails(setDoc(doc(owner, 'tenants/t1/members/x'), { authUid: 'x', role: 'OWNER', isActive: true, tenantId: 't1' })));

console.log('Store data isolation');
await check('owner writes product', () =>
  assertSucceeds(setDoc(doc(owner, 'tenants/t1/products/p1'), { name: 'Dal', sellingPricePaise: 14000, stockMilli: 10000, updatedAt: now })));
await check('stranger cannot read products', () => assertFails(getDoc(doc(stranger, 'tenants/t1/products/p1'))));
await check('stranger cannot read store', () => assertFails(getDoc(doc(stranger, 'tenants/t1'))));
await check('cashier reads product', () => assertSucceeds(getDoc(doc(cashier, 'tenants/t1/products/p1'))));
await check('cashier can reduce stock (sale)', () =>
  assertSucceeds(updateDoc(doc(cashier, 'tenants/t1/products/p1'), { stockMilli: increment(-500), updatedAt: now + 1 })));
await check('cashier cannot change price', () =>
  assertFails(updateDoc(doc(cashier, 'tenants/t1/products/p1'), { sellingPricePaise: 1 })));
await check('cashier creates bill', () =>
  assertSucceeds(setDoc(doc(cashier, 'tenants/t1/bills/b1'), { billNumber: 'SH-K7Q-0001', grandTotalPaise: 7000, status: 'COMPLETED', paymentStatus: 'PAID' })));
await check('cashier cannot void bill', () =>
  assertFails(updateDoc(doc(cashier, 'tenants/t1/bills/b1'), { status: 'VOIDED' })));
await check('owner voids bill', () => assertSucceeds(updateDoc(doc(owner, 'tenants/t1/bills/b1'), { status: 'VOIDED', paymentStatus: 'REFUNDED' })));
await check('owner cannot change bill amount', () => assertFails(updateDoc(doc(owner, 'tenants/t1/bills/b1'), { grandTotalPaise: 1 })));

console.log('Subscription control');
await check('owner edits shop profile / UPI', () =>
  assertSucceeds(updateDoc(doc(owner, 'tenants/t1'), { upiId: 'sharma@okaxis', updatedAt: now })));
await check('owner cannot extend own plan', () =>
  assertFails(updateDoc(doc(owner, 'tenants/t1'), { currentPeriodEndsAt: now + 999 * DAY })));
await check('owner cannot switch plan', () => assertFails(updateDoc(doc(owner, 'tenants/t1'), { subscriptionPlanId: 'plan_pro' })));
await check('admin assigns plan', () =>
  assertSucceeds(updateDoc(doc(admin, 'tenants/t1'), { subscriptionPlanId: 'plan_pro', subscriptionStatus: 'ACTIVE', currentPeriodEndsAt: now + 30 * DAY })));
await check('admin reads any store', () => assertSucceeds(getDoc(doc(admin, 'tenants/t1/products/p1'))));
await check('owner cannot edit plans', () => assertFails(setDoc(doc(owner, 'plans/plan_pro'), { monthlyPricePaise: 1 })));
await check('admin edits plans', () => assertSucceeds(setDoc(doc(admin, 'plans/plan_pro'), { monthlyPricePaise: 59900 })));

console.log('Activity log & plan requests');
await check('owner logs a plan request', () =>
  assertSucceeds(setDoc(doc(owner, 'auditLogs/a1'), { tenantId: 't1', action: 'PLAN_UPGRADE_REQUESTED', createdAt: now })));
await check('owner cannot forge admin approval', () =>
  assertFails(setDoc(doc(owner, 'auditLogs/a2'), { tenantId: 't1', action: 'ADMIN_PLAN_ASSIGNED', createdAt: now })));
await check('stranger cannot log into another store', () =>
  assertFails(setDoc(doc(stranger, 'auditLogs/a3'), { tenantId: 't1', action: 'X', createdAt: now })));
await check('member lists own store logs (query by tenantId)', () =>
  assertSucceeds(getDocs(query(collection(owner, 'auditLogs'), where('tenantId', '==', 't1')))));
await check('stranger cannot list store logs', () =>
  assertFails(getDocs(query(collection(stranger, 'auditLogs'), where('tenantId', '==', 't1')))));
await check('admin lists all logs', () => assertSucceeds(getDocs(collection(admin, 'auditLogs'))));

console.log('Sign-in lookups');
await check('user finds own memberships across stores', () =>
  assertSucceeds(getDocs(query(collectionGroup(cashier, 'members'), where('authUid', '==', 'cashierUid')))));
await check('user cannot look up someone else', () =>
  assertFails(getDocs(query(collectionGroup(stranger, 'members'), where('authUid', '==', 'cashierUid')))));
await check('non-admin cannot read admin list', () => assertFails(getDoc(doc(owner, 'platformAdmins/adminUid'))));
await check('admin can confirm own admin doc', () => assertSucceeds(getDoc(doc(admin, 'platformAdmins/adminUid'))));

console.log('Suspension & deactivation');
await env.withSecurityRulesDisabled(async (ctx) => {
  await updateDoc(doc(ctx.firestore(), 'tenants/t1'), { isSuspended: true });
});
await check('suspended store cannot bill', () =>
  assertFails(setDoc(doc(cashier, 'tenants/t1/bills/b2'), { billNumber: 'SH-K7Q-0002', grandTotalPaise: 100 })));
await check('owner deactivates cashier', () => assertSucceeds(updateDoc(doc(owner, 'tenants/t1/members/cashierUid'), { isActive: false })));
await check('deactivated cashier loses access', () => assertFails(getDoc(doc(cashier, 'tenants/t1/products/p1'))));
await check('owner cannot deactivate themself', () => assertFails(updateDoc(doc(owner, 'tenants/t1/members/ownerUid'), { isActive: false })));

await env.cleanup();
console.log(`\n${passed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
