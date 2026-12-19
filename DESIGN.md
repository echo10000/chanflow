# ChanFlow

A native Android reader for 4chan media, with a continuous vertical feed and an offline library.

Revised after the first preview was rejected as a generic dashboard.

References studied in browser: Cosmos Explore's natural image proportions and dense
image wall; Are.na's quiet metadata and straightforward collection navigation;
TikTok's desktop modular playback view. Primary references:
https://www.cosmos.so/ , https://www.are.na/root/interface ,
https://newsroom.tiktok.com/new-features-bring-tiktok-magic-to-desktop?lang=en

The reader uses charcoal (#101114), raised graphite (#1D1F24), cool gray
(#B1B4BC), warm white (#F6F5F2), and orange (#FF9069). The light theme uses
a deeper orange (#B23A12) for legibility. Reserve orange for active controls,
progress, and the double slash in the wordmark. Use compact sans serif type
for titles and monospace for board codes.

Gallery covers carry a bottom fade so the thread title and controls stay
legible. List view pairs thumbnails with post excerpts. Both views open the
discussion from the reply count and offer Watch and Hide in the thread menu.
Keep board shortcuts visible while searching. Show progress in saved folders
and separate offline downloads, viewing history, and watched discussions.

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
