# ChanFlow

A native Android reader for 4chan media, with a continuous vertical feed and an offline library.

Revised after the first preview was rejected as a generic dashboard.

References studied in browser: Cosmos Explore's natural image proportions and dense
image wall; Are.na's quiet metadata and straightforward collection navigation;
TikTok's desktop modular playback view. Primary references:
https://www.cosmos.so/ , https://www.are.na/root/interface ,
https://newsroom.tiktok.com/new-features-bring-tiktok-magic-to-desktop?lang=en

The catalog pairs a warm paper board heading (#E7E6D7) with a charcoal canvas.
Use serif type for page headings and text-only threads, sans serif for attachment
titles and controls, and monospace for board codes. Sage (#BED69F) marks the
selected board and interactive details.

Open media from the thumbnail or title. The reply count opens the discussion.
Text-only threads open directly in reading view. Place Hide in each thread’s
options menu. Give the player a short rail for frequent actions and keep sizing
and file removal in the media options beside the caption. Downloads opens to
thread folders with mosaic covers. Search, sorting, and selection share a
disclosure above the collection. Recently watched has its own tab.

Navigation: up/down stays within a thread; left/right changes threads on the same
board. Board changes are explicit via the board picker. Back restores the catalog or
folder scroll position, and returning to a thread restores its last opened file.
Chance's local collections and KurobaEx's thread tabs/downloads informed the thread
organization, rather than flattening all downloaded files into a single feed:
https://github.com/moffatman/chan and https://github.com/K1rakishou/Kuroba-Experimental.

Compared with a generic short-video clone: preserve images' original aspect ratios,
keep the thread context one tap away, and clearly distinguish streaming cache from
permanently saved files. No engagement counters, fake followers or recommendation claims.

Performance: one player per feed, settled-page playback, bounded caches, background
image decoding, paged/lazy UI composition, cancellation and stale-response protection.
