import test from 'node:test';
import assert from 'node:assert/strict';
import { getHomePath } from './routeUtils.js';

test('unauthenticated users are sent to login', () => {
  assert.equal(getHomePath(null), '/login');
});

test('admins and baristas are sent to dashboard', () => {
  assert.equal(getHomePath({ roles: ['ROLE_ADMIN'] }), '/dashboard');
  assert.equal(getHomePath({ roles: ['ROLE_BARISTA'] }), '/dashboard');
});

test('cashiers are sent to point of sale', () => {
  assert.equal(getHomePath({ roles: ['ROLE_CASHIER'] }), '/pos');
});

test('inventory managers and unknown roles use inventory', () => {
  assert.equal(getHomePath({ roles: ['ROLE_INVENTORY_MANAGER'] }), '/inventory');
  assert.equal(getHomePath({ roles: [] }), '/inventory');
});

test('missing or malformed roles do not crash routing', () => {
  assert.equal(getHomePath({}), '/inventory');
  assert.equal(getHomePath({ roles: 'ROLE_ADMIN' }), '/inventory');
});
