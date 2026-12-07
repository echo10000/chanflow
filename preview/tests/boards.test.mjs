import test from 'node:test';
import assert from 'node:assert/strict';
import {parseBoards, addBoard, removeBoard, moveBoard, DEFAULT_BOARDS} from '../public/boards.js';
import {pinWatch, unseen, applyPulse, markSeen} from '../public/watches.js';

test('an added board is still there after a restart and after switching boards', () => {
  const saved = JSON.stringify(addBoard(parseBoards(null), 'fit'));
  const restored = parseBoards(saved);
  assert.ok(restored.includes('fit'));
  assert.ok(restored.includes('w'));
  assert.deepEqual(restored, parseBoards(JSON.stringify(restored)));
  assert.equal(removeBoard(restored, 'fit').includes('fit'), false);
});

test('clearing every board stays empty and reordering keeps the saved order', () => {
  assert.deepEqual(parseBoards(null), DEFAULT_BOARDS);
  assert.deepEqual(parseBoards('[]'), []);
  assert.deepEqual(moveBoard(['w', 'g', 'fit'], 'fit', -1), ['w', 'fit', 'g']);
});

test('the first watch check sets a baseline and later replies raise a badge', () => {
  const pinned = pinWatch([], {board:'w', thread:7, title:'Cats', replies:0, images:0, seenReplies:-1, seenImages:-1, dead:false});
  const baseline = applyPulse(pinned[0], {title:'Cats', replies:4, images:2, archived:false});
  assert.equal(unseen(baseline), false);
  const updated = applyPulse(baseline, {title:'Cats', replies:6, images:2, archived:false});
  assert.equal(unseen(updated), true);
  assert.equal(unseen(markSeen(updated)), false);
  assert.equal(unseen(applyPulse(updated, null, true)), false);
});
