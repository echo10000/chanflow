export function unseen(item) {
  return !item.dead && item.seenReplies >= 0 && (item.replies > item.seenReplies || item.images > item.seenImages);
}
export function pinWatch(list, item) {
  const key = `${item.board}_${item.thread}`;
  return [item, ...list.filter(row => `${row.board}_${row.thread}` !== key)];
}
export function applyPulse(item, pulse, missing = false) {
  if (missing || !pulse) return {...item, dead: true};
  if (item.seenReplies < 0) return {...item, title: pulse.title || item.title, replies: pulse.replies, images: pulse.images, seenReplies: pulse.replies, seenImages: pulse.images, archived: !!pulse.archived, dead: false};
  return {...item, title: pulse.title || item.title, replies: pulse.replies, images: pulse.images, archived: !!pulse.archived, dead: false};
}
export function markSeen(item) {
  return {...item, seenReplies: Math.max(0, item.replies), seenImages: Math.max(0, item.images)};
}
