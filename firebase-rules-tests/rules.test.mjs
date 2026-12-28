// Firestore security-rules unit tests for Arena X.
// Run with: npm install && npm test   (inside firebase-rules-tests/)
// Requires a JDK for the Firestore emulator.

import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { describe, test, before, after, beforeEach } from 'node:test';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, collection, addDoc } from 'firebase/firestore';

const rules = readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8');

let testEnv;

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: 'demo-arena-x',
    firestore: { rules, host: '127.0.0.1', port: 8080 },
  });
});

after(async () => {
  await testEnv.cleanup();
});

beforeEach(async () => {
  await testEnv.clearFirestore();
});

const player = (uid) => testEnv.authenticatedContext(uid).firestore();
const adminDb = () => testEnv.authenticatedContext('admin_uid', { admin: true }).firestore();
const anon = () => testEnv.unauthenticatedContext().firestore();

// Seed a user document directly (bypasses rules like the engine).
async function seedUser(uid, extra = {}) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await setDoc(doc(ctx.firestore(), 'users', uid), {
      uid,
      email: `${uid}@test.com`,
      displayName: 'Player',
      ign: 'Player',
      ffUid: '',
      role: 'PLAYER',
      usableBalance: 100,
      bonusBalance: 0,
      referralBalance: 0,
      walletBalance: 100,
      ...extra,
    });
  });
}

describe('users', () => {
  test('owner can read own profile; others cannot', async () => {
    await seedUser('p1');
    await seedUser('p2');
    await assertSucceeds(getDoc(doc(player('p1'), 'users', 'p1')));
    await assertFails(getDoc(doc(player('p1'), 'users', 'p2')));
    await assertFails(getDoc(doc(anon(), 'users', 'p1')));
  });

  test('owner cannot increase any balance', async () => {
    await seedUser('p1');
    await assertFails(updateDoc(doc(player('p1'), 'users', 'p1'), { usableBalance: 101 }));
  });

  test('owner CAN update profile fields without sending balances (the rules must not force a full doc)', async () => {
    await seedUser('p1');
    await assertSucceeds(updateDoc(doc(player('p1'), 'users', 'p1'), { ign: 'NewName' }));
  });

  test('owner cannot change role or ban state', async () => {
    await seedUser('p1');
    await assertFails(updateDoc(doc(player('p1'), 'users', 'p1'), { role: 'ADMIN' }));
    await assertFails(updateDoc(doc(player('p1'), 'users', 'p1'), { isBanned: true, bannedUntil: 0 }));
  });

  test('banned owner cannot update profile', async () => {
    await seedUser('p1', { isBanned: true, bannedUntil: 0 });
    await assertFails(updateDoc(doc(player('p1'), 'users', 'p1'), { ign: 'X' }));
  });

  test('admin can adjust balances (engine/admin path)', async () => {
    await seedUser('p1');
    await assertSucceeds(updateDoc(doc(adminDb(), 'users', 'p1'), { usableBalance: 500, walletBalance: 500 }));
  });

  test('create requires PLAYER role and zero balances', async () => {
    const base = { uid: 'p9', email: 'p9@test.com', displayName: 'P', ign: 'P', ffUid: '', role: 'PLAYER', usableBalance: 0, bonusBalance: 0, referralBalance: 0, walletBalance: 0 };
    await assertSucceeds(setDoc(doc(player('p9'), 'users', 'p9'), base));
    await assertFails(setDoc(doc(player('p8'), 'users', 'p8'), { ...base, uid: 'p8', role: 'ADMIN' }));
    await assertFails(setDoc(doc(player('p7'), 'users', 'p7'), { ...base, uid: 'p7', usableBalance: 50 }));
  });
});

describe('tournaments & registrations', () => {
  async function seedTournament() {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'tournaments', 't1'), {
        id: 't1', title: 'Cup', mode: 'BATTLE_ROYALE', format: 'SOLO', mapName: 'Bermuda',
        slotsTotal: 10, slotsFilled: 1, status: 'REGISTRATION_OPEN', entryFee: '₹10',
      });
    });
  }

  test('tournaments are publicly readable', async () => {
    await seedTournament();
    await assertSucceeds(getDoc(doc(anon(), 'tournaments', 't1')));
  });

  test('players cannot increment slotsFilled anymore', async () => {
    await seedTournament();
    await assertFails(updateDoc(doc(player('p1'), 'tournaments', 't1'), { slotsFilled: 2 }));
  });

  test('players cannot create registrations; owner can read own registration', async () => {
    const reg = { id: 't1_p1', tournamentId: 't1', userId: 'p1', ign: 'P', ffUid: '1234567', slotNumber: 1, registeredAt: 1, refunded: false };
    await assertFails(setDoc(doc(player('p1'), 'registrations', 't1_p1'), reg));
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'registrations', 't1_p1'), reg);
    });
    await assertSucceeds(getDoc(doc(player('p1'), 'registrations', 't1_p1')));
    await assertFails(getDoc(doc(player('p2'), 'registrations', 't1_p1')));
  });
});

describe('deposits', () => {
  const baseDeposit = (uid) => ({
    id: `AX1_${uid}`, orderId: `AX1_${uid}`, gateway: 'ARENAPAY_UPI', userId: uid,
    userEmail: `${uid}@test.com`, amount: 100, status: 'INITIATED', requestedAt: Date.now(),
  });

  test('owner can create INITIATED deposit; others cannot read it', async () => {
    await assertSucceeds(setDoc(doc(player('p1'), 'deposits', 'AX1_p1'), baseDeposit('p1')));
    await assertFails(getDoc(doc(player('p2'), 'deposits', 'AX1_p1')));
  });

  test('owner may only submit a UTR (PENDING), never self-approve', async () => {
    await seedUser('p1');
    await assertSucceeds(setDoc(doc(player('p1'), 'deposits', 'AX1_p1'), baseDeposit('p1')));
    await assertFails(updateDoc(doc(player('p1'), 'deposits', 'AX1_p1'), { status: 'APPROVED', approvedAt: Date.now() }));
    await assertSucceeds(updateDoc(doc(player('p1'), 'deposits', 'AX1_p1'), { status: 'PENDING', utr: '123456789012' }));
  });

  test('admin can approve a deposit', async () => {
    await seedUser('p1');
    await assertSucceeds(setDoc(doc(player('p1'), 'deposits', 'AX1_p1'), baseDeposit('p1')));
    await assertSucceeds(updateDoc(doc(adminDb(), 'deposits', 'AX1_p1'), { status: 'APPROVED', approvedAt: Date.now() }));
  });
});

describe('promos, otps, mail, transactions', () => {
  test('players cannot mutate promo counters', async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'promos', 'ARENA50'), { code: 'ARENA50', bonusAmount: 50, maxUses: 100, usedCount: 0, active: true });
    });
    await assertFails(updateDoc(doc(player('p1'), 'promos', 'ARENA50'), { usedCount: 1 }));
  });

  test('anonymous cannot create email OTP records', async () => {
    await assertFails(setDoc(doc(anon(), 'email_otps', 'x_test_com'), {
      email: 'x@test.com', otpHash: 'a'.repeat(64), expiresAt: Date.now() + 300000,
    }));
  });

  test('players cannot use the mail queue as a relay', async () => {
    await assertFails(addDoc(collection(player('p1'), 'mail'), {
      to: ['victim@example.com'], message: { subject: 'hi', text: 'spam' },
    }));
  });

  test('players cannot write credit ledger rows', async () => {
    await assertFails(setDoc(doc(player('p1'), 'transactions', 'tx1'), {
      id: 'tx1', userId: 'p1', title: 'Fake', type: 'DEPOSIT', amount: 1000, isCredit: true, status: 'SUCCESS',
    }));
  });
});

describe('device_referrals & referrals', () => {
  test('player can claim only their own device fingerprint and cannot read others', async () => {
    const fp = { deviceFingerprint: 'HW_ABC', claimedByUid: 'p1', referralCodeUsed: 'AX1234' };
    await assertSucceeds(setDoc(doc(player('p1'), 'device_referrals', 'HW_ABC'), fp));
    await assertFails(setDoc(doc(player('p2'), 'device_referrals', 'HW_XYZ'), { ...fp, claimedByUid: 'p1' }));
    await assertFails(getDoc(doc(player('p2'), 'device_referrals', 'HW_ABC')));
  });

  test('referred user can create a PENDING zero-commission referral, never a rewarded one', async () => {
    const ref = { id: 'r1', referrerId: 'p2', referredUserId: 'p1', status: 'PENDING', commissionEarned: 0, rewardAmount: 0 };
    await assertSucceeds(setDoc(doc(player('p1'), 'referrals', 'r1'), ref));
    await assertFails(setDoc(doc(player('p1'), 'referrals', 'r2'), { ...ref, id: 'r2', commissionEarned: 100 }));
    await assertFails(updateDoc(doc(player('p1'), 'referrals', 'r1'), { status: 'COMPLETED', commissionEarned: 100 }));
  });
});

describe('default deny', () => {
  test('unknown collections are closed', async () => {
    await assertFails(setDoc(doc(player('p1'), 'random_secret', 'x'), { a: 1 }));
    await assertFails(getDoc(doc(anon(), 'random_secret', 'x')));
  });
});
