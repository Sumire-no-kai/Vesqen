---
name: Vesqen
description: Paper & Sound, a quiet visual system for local listening and auditable playback.
colors:
  paper: "#F3EFE6"
  paper-raised: "#FBF9F4"
  paper-nav: "#F6F3EC"
  ink: "#1A1A16"
  ink-muted: "#5E5A50"
  hairline-light: "ink at 13%"
  radio-idle-light: "#7C776B"
  moss-deep: "#536B1E"
  on-moss: "#FFFFFF"
  amber-deep: "#7A4F00"
  error-light: "#BA1A1A"
  night: "#151411"
  night-raised: "#1E1C18"
  night-nav: "#191814"
  night-text: "#EDE8DC"
  night-muted: "#A8A294"
  hairline-dark: "night-text at 13%"
  radio-idle-dark: "#8A8578"
  moss-bright: "#BFD66B"
  amber-bright: "#F2C36B"
  error-dark: "#FFB4AB"
  signal-moss: "#9FBF4B"
typography:
  page-title:
    fontFamily: "Noto Serif SC SemiBold (Traditional Chinese: Noto Serif TC; Japanese: Noto Serif JP), bundled subsets (page-title characters and printable ASCII)"
    fontWeight: 600
    sizes: "32/38 sp; compact and pages opened from Settings 22/28 sp"
  title:
    fontFamily: "Instrument Serif, system serif (Songti where present)"
    fontWeight: 400
    sizes: "34/38, 28/31 sp; album page, track details and compact landscape Now 22/28 sp"
    use: "names of music only"
  heading:
    fontFamily: "Instrument Sans, system sans for Chinese"
    fontWeight: 500
    sizes: "22/28, 19/24, 17/22 sp"
  body:
    fontFamily: "Instrument Sans, system sans for Chinese"
    sizes: "16/24, 15/23, 13/19 sp"
  label:
    fontFamily: "Instrument Sans"
    fontWeight: 600
    sizes: "15/20, 12/16 sp"
  data:
    fontFamily: "Instrument Sans"
    fontWeight: 500
    fontSize: "13sp"
    lineHeight: "18sp"
    fontFeature: "tnum"
  code:
    fontFamily: "monospace"
    use: "JSON previews and literal identifiers only"
rounded:
  album: "4dp"
  control: "12dp"
  surface: "16dp"
  mini-player: "32dp"
  pill: "999dp"
spacing:
  xxs: "4dp"
  xs: "8dp"
  sm: "12dp"
  md: "16dp"
  lg: "24dp"
  xl: "32dp"
components:
  paper-card:
    backgroundColor: "{colors.paper-raised} / {colors.night-raised}"
    border: "1dp hairline"
    rounded: "{rounded.surface}"
  list-row:
    minHeight: "56dp, 64dp with a description or in the queue, 68dp for albums and other collections, 72dp for songs"
    separator: "1dp hairline, inset 16dp"
  mini-player:
    height: "64dp"
    rounded: "{rounded.mini-player}"
    elevation: "2dp warm shadow, 1dp hairline"
  compact-navigation:
    height: "56dp plus the system inset"
    backgroundColor: "{colors.paper-nav} / {colors.night-nav}"
    selection: "ink label at 600 with a 16 x 2dp Moss mark, no pill"
  touch-target:
    minimum: "48dp"
---

# Design System: Vesqen

This file is the visual and interaction baseline. The board values and their reasoning live in [docs/redesign/B_PAPER_AND_SOUND.md](docs/redesign/B_PAPER_AND_SOUND.md); where the two differ, the code and this file describe what ships. The 2026-10-07 review behind this version is recorded in [docs/redesign/REVIEW_2026-10.md](docs/redesign/REVIEW_2026-10.md).

## Overview

**North star: liner notes.** Vesqen reads like the sleeve of a record you own: warm paper, a serif title, small factual notes, and nothing that sells. Playback comes first; the evidence of how the sound travels sits one deliberate tap away and is written as plainly as a credit on a sleeve.

The four destinations are **Library**, **Now**, **Chain** and **Settings**. Library is where people start. Now is the focused player. Chain is the evidence page. Settings holds output modes, privacy and app information. About, track details, the queue, the privacy policy and licenses are secondary pages or sheets, never tabs.

**Key characteristics**

- Light and dark are complete counterparts with the same hierarchy; the system theme decides.
- One Moss accent for actions, selection and positive evidence, used sparingly.
- Paper cards with a hairline border group rows; rows are ruled by hairlines, not separated by gaps or fills.
- Now's background follows the album cover; nothing else does.
- Technical detail is progressive: the track list shows title, artist and cover; formats live in track details; measurements live in Chain.

**The progressive proof rule.** The track list contains title, artist, artwork, playback state and the overflow action only.

## Colors

All text roles meet WCAG AA on every surface they use. Measured 2026-10-07 with the WCAG formula; `PaperAndSoundColorTest` guards the token pairs.

| Text role | Light: paper / raised / nav | Dark: night / raised / nav |
| --- | --- | --- |
| Body (`ink`, `night-text`) | 15.2 / 16.6 / 15.8 | 15.1 / 13.9 / 14.5 |
| Secondary (`ink-muted`, `night-muted`) | 6.0 / 6.5 / 6.2 | 7.3 / 6.7 / 7.0 |
| Moss text and icons (`moss-deep`, `moss-bright`) | 5.2 / 5.7 / 5.4 | 11.4 / 10.6 / 11.0 |
| Warning (`amber-deep`, `amber-bright`) | 6.2 / 6.8 / 6.4 | 11.2 / 10.4 / 10.8 |
| Error | 5.6 / 6.1 / 5.8 | 10.9 / 10.0 / 10.5 |
| Idle radio and checkbox outline (non-text, 3:1 needed) | 3.9 / 4.2 / 4.0 | 5.0 / 4.6 / 4.8 |

Labels on filled Moss buttons: 6.0:1 (white on `moss-deep`), 11.4:1 (`night` on `moss-bright`).

- **Moss** (`moss-deep` light, `moss-bright` dark) marks primary actions, the selected bottom navigation item, the playing row, progress and the ACTIVE and VERIFIED evidence states. `signal-moss` is the mark's own colour and appears only in the logo.
- **Amber** is a recoverable warning, such as a recent-events warning or the strict output stopped evidence chip. It never raises an evidence claim.
- **Error** is a failure or destructive action only.
- **Album tint.** Now's background, and an open album in Library, take the cover's dominant hue at fixed lightness and capped chroma (B §2.3), so `ink-muted` keeps at least 5.26:1 at every hue. Text, controls, chips, hairlines, navigation and the mini-player never follow the cover. No cover means plain `paper` or `night`.
- **No dynamic colour.** Android wallpaper colours never change the mark or the meaning of evidence, warning or error states.

### Evidence states

| State | Label (all languages) | Treatment |
| --- | --- | --- |
| System output | `SYSTEM MIXED` | Neutral chip, never Moss |
| Strict output possible | `BIT-PERFECT AVAILABLE` | Moss outline, open-circle icon |
| Strict output starting | `BIT-PERFECT REQUESTED` | Moss outline |
| Strict output on | `BIT-PERFECT ACTIVE` | Filled Moss, solid dot |
| Verified by a signed record | `BIT-PERFECT VERIFIED` | Moss outline with shield; the record ID and method are always shown |
| Strict output stopped | `STRICT OUTPUT STOPPED` | Amber outline and failure icon. The localized title and body explain why output stopped. |

**The fixed-code rule.** Evidence chips show the same English code in every language, so the app, the website and bug reports use one vocabulary. The title and explanation beside a chip are localized and never repeat the chip.

**The no-promotion rule.** A lossless file is not bit-perfect, an active path is not verified, and Bluetooth is never bit-perfect. Colour alone never moves one state to another.

## Typography

- **Page titles** ("Library", "Chain", "Settings" and the pages opened from them) use a bundled Noto Serif SC SemiBold in every language, so they read as titles above the names. The font is cut down to printable ASCII, the em dash and the characters of the strings listed in `tools/title_font_strings.txt` (`tools/subset_title_font.py`, about 37 KB), so it looks the same on every Android version and phone. Traditional Chinese uses its own cut of Noto Serif TC SemiBold in `res/font-b+zh+Hant` (about 43 KB) and Japanese a cut of Noto Serif JP SemiBold in `res/font-ja` (about 46 KB), so the titles use each language's glyph forms. Code marks these with `pageTitle()`. Owner decision, 2026-10-10.
- **Names of music** use Instrument Serif at weight 400 only at header sizes, with the system serif as fallback so Chinese uses Songti where the phone has it (Android 10 and later; Android 8–9 fall back to the system sans): the track title in Now, the album, artist or playlist page header, and the track details title. Code marks each of these with `serif()`.
- **Names at list size** use the sans, Instrument Sans Medium with the system sans for Chinese and Japanese: 17 sp in song rows, the album shelf and the mini player, and 19 sp in album, artist, folder, genre and playlist rows and the Chain summary. Instrument Serif is a condensed display face and reads poorly at these sizes, and one family per row treats Latin and CJK names alike. Owner decision, 2026-10-16, after a side-by-side test on the iQOO.
- **Headings that are not names** use Instrument Sans at weight 500: Settings group titles, sheet and dialog titles, Chain section and status titles, empty-state titles. Owner decision, 2026-10-10: a card never pairs a Songti heading with sans rows.
- **Body, labels and controls** use Instrument Sans; Chinese uses the system sans.
- **Data** (times, counts, rates, measured values) uses Instrument Sans with tabular figures, so changing digits keep their width. The one exception is the large value of a Chain pinned card, set in the page-title serif (owner decision, 2026-10-16); its route words ("Speaker", "Wired", "Bluetooth") are in the title font list so they do not fall back to the system font. Monospace is only for literal code: the JSON report preview and cookie names in the policy. Monospace never sets a value with a unit; it spread "96  kHz" apart.
- **Eyebrows** (small labels such as "Now" in the Now top bar) use 12 sp at weight 500–600 with wide tracking; Chinese keeps its case and spacing.

**The type scale** has twelve sizes: 34, 32, 28, 27, 22, 19, 17, 16, 15, 13, 12 and 11 sp. 27 sp is the value of a Chain pinned card, 11 sp the A–Z index and the names of the liner-notes rows. Text that shrinks to fit starts at one of them. `DesignScaleTest` finds any other size written into the code.

**The one-line rule.** Track titles truncate after one line in lists; Now and track details show the full title.

## Spacing and margins

- **The scale** is 4, 8, 12, 16, 24 and 32 dp (`VesqenSpacing`). Lines of one text block may stand 1 or 2 dp apart. Icon optics and drawn geometry have named constants. `DesignScaleTest` finds loose numbers in paddings, gaps and spacers.
- **The page margin** is 24 dp on both sides: titles, text, cards, rows and their hairlines start and end there, and text inside a card stands 16 dp further in. What reaches past it is a touch target, never something drawn: a text button hangs its own 12 dp of padding outside the margin (`hangTextButton`), and the last icon of a song row or a sheet ends on it. The icons at both ends of a page's header stand 16 dp from the edge, as in Android's own app bars, and the mini-player floats there too.
- **Under a header** the page begins 16 dp below it, whether with a group title, a card or text. Groups stand 24 dp apart, with 8 dp between a title and its card.
- **Wide windows** (`PageWidth`): the page stays in a centred column, 840 dp for the Library's lists, 720 dp for Settings and the Chain summary, and 568 dp for pages of running text (privacy policy, usage statistics, licenses), which gives a 520 dp line. The header stands in the same column as what it heads. Only the shelf of album covers uses the whole window, and it starts at the column's edge. A drag beside the Library's column scrolls it.
- **The end of a page** runs into the page colour over 24 dp above the mini-player and above the system's gesture area, so no list has a hard edge there. It ends without a fade only on the navigation bar, whose hairline closes it, and on the device report, whose buttons stand there.

## Elevation and surfaces

Flat paper by default. Grouping comes from one paper-raised card with a 1 dp hairline border; rows inside are separated by inset hairlines that end at the border. Shadows appear only on surfaces that physically float: the mini-player (2 dp, warm; it ends in the gap above the navigation, so the bar's edge stays clean, #490), menus, dialogs, bottom sheets and the cover in Now.

**The cover's shadow** falls 26 dp and blurs over 50 dp, warm at 24 % in light and black at 45 % in dark. `coverShadow` draws it, because Android's elevation shadow comes out much fainter than its colour says.

**Menus** (#502) are raised paper with a 1 dp hairline, 12 dp corners and a 2 dp shadow: the hairline draws the edge in both themes, so the shadow stays low. Items use regular body text and 20 dp outlined icons; the chosen one of several orders or modes is semibold with a trailing check and a selected state, so it never depends on colour. In one menu either every item has an icon or none has, so the labels share an edge. Every menu uses `PaperMenu`.

**The no-near-white-block rule.** Never place near-white fills inside a paper card or on paper to separate rows; use hairlines. A row's state shows in its label colour, not in a filled block.

**The concentric rule.** A rounded shape inside another one shares its corner centres: inner radius = outer radius minus the inset. A control or press state flush with an edge takes the container's own corners, and a press state is clipped to the shape it belongs to, never drawn as a square box around it. Once the inset reaches the outer radius the rule no longer applies, as with a chip 18 dp inside a 16 dp card. Cards use the tokens (16 dp surface, 12 dp control); no in-between radii. Owner request, 2026-10-18.

## Components

### Buttons

- Primary: filled Moss, 48 dp minimum height, fully rounded. One primary action per screen.
- Secondary: outlined or text buttons in Moss or ink; the outline is the hairline of the cards. Destructive actions use Error and confirm first.

### Icons

- The app draws its own set, `VesqenIcons`: a 24 dp grid, line icons with round ends and joins, 1.6 lines (1.8 for playback, 2 to 2.2 for the evidence and output cues, which are shown at 14 dp). Solid shapes are kept for play, pause, previous, next, the dots of More, and for states that are on: a favorite, a pinned reading, active strict output. Owner decision, 2026-12-22.
- No Material icons beside them; the library is not a dependency. A new icon follows the same grid and lines and goes into `VesqenIcons`.
- An icon has one meaning. Colour comes from the place that shows it, never from the icon.

### Lists and rows

- Track rows: 48 dp cover, one-line sans title, one-line "artist · album", play indicator on the current track, and a 48 dp overflow button. Rows are ruled by a bottom hairline.
- Settings rows: 56 dp, or 64 dp with a description. A value (version, On/Off) sits left of the chevron; above 130 % text it moves under the title so the title never squeezes into single letters.
- Album detail rows: track number, title, duration and a 48 dp overflow button in a 48 dp row. The number column is at least 20 dp and widens with large text; "01" never wraps.
- Folder rows: the folder's own name is the title; the second line is the track count, then the path above the folder ("3 tracks · Music/Demo"), so a narrow row never cuts off the part that tells folders apart.
- Folder details (#330): a text menu below the heading chooses "This folder only" (default) or "Continue through folders" for the next queue started here. Changing the choice does not start playback. Now's More menu offers Previous/Next folder when the current queue has a reachable different folder; unavailable directions are disabled. A folder jump preserves the playing or paused state. Use the existing text-button/menu treatment and accessibility semantics.

### Library

- Text tabs (Songs, Albums, Artists, Folders, Genres, Playlists) keep their labels 24 dp apart and scroll horizontally. Where all six fit with 12 to 24 dp between them and 16 dp after the last, as the Chinese labels do at 360 dp, they share the width and the row stays still (#498). Where they do not fit and 24 dp would put the window's edge between two labels, as at 130 % text, they move closer in the same range until the next label shows in the fade; otherwise the row looks complete. Each touch target is at least 48 dp wide and meets its neighbours without overlapping, so two short labels stand up to 18 dp apart there. The selected tab uses Medium weight, ink text and a 2 dp ink underline as wide as its label. Other tabs use muted ink. In a window under 480 dp tall and at least 600 dp wide (800 dp with 200 % text), such as a phone on its side, they stand in the title's row, and beside the field during a search, which leaves 48 dp more for the list.
- Header actions: search, sort, Favorites (heart) and a menu for adding folders and rescanning.
- **Scan card** (#325), under the tabs on the root lists, only while a scan runs or is paused, or a source has a problem. One line says what the scan is doing, with the count of the current source in this run and no percentage: "Scanning Music, 1326 tracks checked so far", "Pausing the scan…", "Updating the library…". A problem names its source above the reason, with Rescan library and Manage music sources below. A scan the user started ends with one snackbar; the scan at launch ends silently.
- **Music sources sheet:** each source has its name, its status or reason, and the unsupported files its last scan skipped. A folder without access gets Restore access before Remove, on a line of their own.
- **Sort menu:** the current order gets a trailing check and a selected state; the A–Z index switch sits above the orders, set apart by a divider.
- Search takes the title's row, so it costs the list no height (#497): an arrow that closes it, the field and the sort menu, with the tabs below. The field is a 48 dp pill: the search icon and the clear button sit on the centres of its ends. The clear button only empties the text and keeps the keyboard; the arrow and Back close the search and return to the scroll position from before it. In Favorites the field says that it searches Favorites.
- An open album is a page of its own (#489): a back button replaces the title and the tabs, and one paper card holds, on the page margins, the 104 dp cover beside the title, the artist, the format and the play button, then the tracks. Where that leaves the title less than 136 dp at 100 % text, scaled with the text size, the cover, title, facts and button stack in the middle. An album opened from a search holds only the matches, so the search row and the tabs stay above it.
- **A–Z index:** a 24 dp strip along the right edge, 11 dp letters, missing letters at 25 %, the selected letter in Moss. Dragging shows a 56 dp letter bubble beside the finger that takes no layout space. Windows under 420 dp tall, text above 120 % and TalkBack get an "A–Z" button that opens a letter picker with 48 dp rows instead. It is 48 dp wide and widens with its text, which keeps 8 dp from the edge of the screen. Shown only in unfiltered Songs sorted by title.
- Favorites and playlists have one row under the title: the song count on the left and Edit order on the right, the action only with two or more songs and no row while the list is empty (#500). While the order is edited the hint, Cancel and Save take that row, and the title, tabs, search and sort stay in their places, disabled, so the list stays put; a long hint wraps beside its buttons. Where large text would make the row taller than its buttons, they go to a line of their own, on the right. Reordering uses a 48 dp drag handle and Move up / Move down accessibility actions.
- Until the catalog has been read once, the library shows loading rows, never the empty state. They have the margins, height and hairlines of the song rows, and the tabs, search and sort already stand in their places (search and sort disabled), so nothing moves when the songs arrive. Without music access the page that follows has no tabs, so neither does the loading page.

### Mini-player

- A 64 dp paper-raised capsule floating 4 dp above the navigation: cover, title, artist, previous, play/pause, next. The non-button area opens Now.
- Inner curves share a centre with the capsule ends, 32 dp in from each end: the 44 dp cover is round (the one place a cover is not a 4 dp square), the open-Now press state is a pill inset 4 dp, and the next button sits on the right-hand centre. Previous, play/pause and next draw 40 dp circles inside 48 dp targets. Owner decision, 2026-10-17.
- At most 560 dp wide; on wider windows it stays centred instead of stretching edge to edge.
- Above 150 % text only the title shows; the artist is still read out by TalkBack.
- In every language a line is no taller than one of Instrument Sans (1.22 em), so title and artist both fit up to 150 % although the system fonts behind Chinese and Japanese text have taller lines. Their baselines stay close to those of English lines.
- When a track plays without strict output, a short notice in Amber takes the artist's place. Its negation comes early ("Not bit-perfect", 本曲未严格输出, 非 bit-perfect), so it still shows where a narrow window or large text cuts the line; Now and Chain keep the full sentence.
- The title is one line and a title that does not fit ends in an ellipsis; it does not scroll. The full title is in Now, as in common Android players (Huawei Music, NetEase Cloud Music). Owner decision, 2026-10-29 (#143 Q13).
- On a capsule narrower than 340 dp at 150 % text or more, Previous is left out so the title keeps room; Previous stays in Now. Owner decision, 2026-10-22 (#35).

### Now

- **Focus mode.** With a track, Now takes the whole window: the bottom bar and the rail yield, and the top-left collapse button or Android Back returns to where Now was opened. Without a track, Now shows its empty state, which leads to the Library, with the navigation.
- Top bar: collapse on the left, "Now" with the queue position in the middle ("4 of 24", or "4 / 24" where large text leaves no room; a screen reader always reads the first), the queue and More on the right. More holds Show cover or Show lyrics, Import lyrics, Adjust lyrics timing (only while lyrics with times are shown), Remove lyrics (only for imported lyrics), Sleep timer, Track information and, when the phone can rotate, the orientation toggle. Owner decision, 2026-10-30 (#169).
- **Sleep timer** (#326): More opens a sheet with one list of choices (After this track, 15, 30, 45 and 60 minutes, Custom time) and, in a second card, the switch that lets a countdown play the current track to its end. A tap on a choice starts it. While a timer runs, its status and Turn off sit above the list, and a 48 dp moon button stands right of the collapse button; without a timer that place is empty. The sheet closes only after the playback service has applied the choice. Before playback has started the choices are disabled and a line says why. The status counts whole minutes and changes once a minute.
- **Messages** in Now: a small pill at the top, under the bar, says what a control has just done (playback order 1.5 s, sleep timer 3 s). It is a polite live region, wraps instead of cutting text off, and never takes a touch.
- Cover as wide as the content, up to 360 dp, shrinking to 164 dp while the liner notes are open; under 64 dp it is dropped rather than squeezed. Then the serif title, "artist — album", progress with both times 8 dp under its line, transport (playback order, previous, play/pause, next, favorite) and the liner notes. Height the cover cannot use is shared above and below the cover, so the transport and the liner notes sit at the bottom on tall phones.
- **Liner notes:** collapsed to one summary line ("FLAC 24/96 · SYSTEM MIXED"); open, they list 01 Source file, 02 Sent to Android and 03 Output and stability with each value and its confidence, then the evidence chip, its explanation, Output mode and Track information. The header puts its name, the summary and the chevron on one 48 dp line while they fit; otherwise the summary goes under the name, with up to 8 dp above and below the two lines. That room comes from the cover, but never takes it under 64 dp. The output declaration is never cut off: where it would be, the format gives way first and then the name, and TalkBack still reads both. Owner decision, 2026-12-13 (#501). The step numbers are the liner-notes metaphor of the B design, not section numbering. Rows 02 and 03 use the Chain page's names: "Sent to Android" for the AudioTrack format, and the output by kind (Speaker, Wired, Bluetooth) rather than Android's route name such as "Phone". Owner decision, 2026-10-22 (#35).
- Landscape is a separate composition: cover or liner notes on the left, identity and controls on the right, system bars hidden. The transport stands 12 dp clear of the line over the liner notes; only a window without that room gives it up. From 480 dp of height at default text, as on a tablet, the title, the progress and the transport form one group beside the middle of the cover, at most 560 dp wide.
- Held upright, a wide window keeps everything under the top bar in a centred column of 560 dp, so the buttons stay together.
- **Long titles** stay on one line and scroll (#491): 2.5 s at the start before the first loop and between loops, 40 dp between the end and the next start, 30 dp a second, three loops. Glyphs fade over 16 dp inside the page margins as they leave at either end. A title that fits is centred and still.
- The page never scrolls; only the open liner notes and the lyrics scroll inside their own region.
- **Lyrics** (#169, owner decisions of 2026-10-30): a tap on the cover or the stage around it puts the lyrics in the cover's place, and a tap anywhere in the lyrics brings the cover back, in every lyrics state (owner decision, 2026-11-03, #209). Scrolling and the buttons in the lyrics area do not switch. More holds the same switch as Show cover or Show lyrics, for accessibility services and keyboards. The choice stays when Now closes, the track changes or the app restarts, so Back leaves Now as before; it does not switch the lyrics off. While the liner notes are open the lyrics take the cover's open size and, like the cover, are left out when that size is under the minimum; in landscape open notes take the left pane and closing them brings the lyrics back.
  - **Timing controls** (#324) stand under the lyrics, below a hairline and without a card, and take their room from the lyrics, never from the transport: the current value with Reset and Close on one line, then "0.5 s earlier" and "0.5 s later" at equal width. The lyrics keep at least a third of the stage. Where the controls do not fit in the rest, as with 200 % text on a 320 dp phone, or where the page has no room for lyrics at all, they open in a sheet instead, with the two steps first so that both are in view at once. On a phone held upright the lyrics stay readable above the sheet; in landscape it covers part of them. The highlighted line moves back to the middle when the controls open or close.
  - Lines are body sans, centred. The current line is the body colour and bold; the others are the secondary colour at the same size, so the highlight never relies on colour alone. A translation sits under its line one step smaller.
  - The current line stays in the middle. Scrolling the lyrics, by touch or through an accessibility service, pauses following; 4 s after the scrolling stops the list returns to the current line. TalkBack pauses following while touch exploration is on. Reduced motion jumps instead of scrolling. While following is paused, a seek line marks the middle of the list: the time of the line under it on the left and a 48 dp Go to this line button on the right, each with a short hairline mark beside it. The button goes to that time and following resumes at once; it does not start a paused track. A plain tap on a line does not seek. TalkBack does not show the seek line; double-tapping a line goes to its time, and so does Enter on a focused line. TalkBack reads each line with its translations as one stop, in order, and announces nothing when the line changes.
  - Plain text without times is shown as is, without a highlight or following.
  - No lyrics: "No lyrics", how to get back to the cover ("Tap an empty area to show the cover", owner decision, 2026-12-13, #501) and Import lyrics; a track that no added folder covers adds one line saying same-name `.lrc` files are read only from added music folders (a MediaStore track under an added folder reads them too from Android 10 on, #208). Unreadable lyrics say so, why, how to get back to the cover, and what to do: an encoding Vesqen cannot identify (save as UTF-8 and import), a file too large to read, or a file that could not be read just now (try again later).
  - In the Library the import result shows in a snackbar like Queue cleared, just above the mini-player while it shows, and after Queue cleared, so it never covers Undo or the mini-player's controls; opening Now dismisses it. On Now, whose edges hold controls at large text and in landscape, a successful import for the song on Now switches Now to the lyrics and is announced once to screen readers as "Lyrics imported", never on a line change. A failed import, or any result for a song that is no longer on Now, is a dialog with one OK button. After the app was closed in the background, Now waits for the player before it shows the result. This Now behaviour was set in the 2026-10-30 review, not by an owner decision, so that no notice covers a control; the owner may change it after testing. Remove lyrics asks first. Track information names the source: imported, same-name `.lrc` file or embedded.

### Chain

- Summary: now playing, the evidence card (chip, localized title, explanation), pinned metrics, the five-step path (source file, decoder, app processing, AudioTrack, route) split into "Vesqen's part" and "the system's part", and the link to the advanced dashboard. The pinned metrics sit right under the evidence card so the headline readings come first and the path is the detail, and they are the audio readings: source file (codec, then bit depth or bit rate and sample rate), what Vesqen hands Android (AudioTrack sample rate and encoding), output (the reported Bluetooth codec, the strict USB format or the kind of route) and underruns. Each card shows its label, one short value, one detail line and the confidence of the weakest fact it shows. With nothing playing a card shows only its label and "—", since the line under the track already says so; CPU, power and the buffer stay in the advanced dashboard (owner decisions, 2026-10-16). A paused card keeps the height it had while playing, so the page does not jump when playback pauses or resumes. A detail line that no card of a row uses takes no space in either state, and before a track has played in this session the cards are only the label and "—" (#492).
- The state is said once, in the line under the track's title and artist (#492): live; some metrics unavailable, with their count; "Paused · Values from the last playback"; "Paused · No playback data yet" when the track has not played in this session, as after the app restores the queue; or "Collecting…" while playback is wanted but no reading of it is in yet. Only an observation that broke off and out-of-date readings add a notice card, because they offer a retry.
- A reading is current only while the track sounds and only if it was taken after the sound last came on, by the monotonic clock. Play alone does not make the kept readings of a pause current, and neither does a sample the page is handed when it opens. Until the first reading after Play the page stays as it was while paused, cards and path title included, with "Collecting…" in the state line. While buffering or without audio focus the cards keep this playback's values, without live wording, so they do not flicker. In the advanced dashboard a value from before this playback is grey.
- From a track change to the first reading of the new track, playing or paused, the summary and the dashboard keep the layout of the readings before: "Collecting…" (or "Paused") in the state line, "—" for every value and blank room for notes, details and charts. No value of one track stands under the title of another. A page that opens before any reading looks the same, without a card that would push the track down and let it jump back (#492).
- A pinned card never cuts its evidence line: it takes a second line where a language needs one ("Measured · not verified" at 360 dp), and the cards of a row stay equally tall. The first reading fills the room that was kept for it.
- Only current readings get live wording: the refresh interval beside "Pinned metrics", the title "Current playback path" and a verdict on Vesqen's part. Out-of-date readings stay visible, and both headings say "Out of date".
- Path stations (#493): a fact's short label and its value share a line; a value too wide for the space, and every value from 125 % text up, goes under its label. A station opens as a whole, one at a time, so it is one target with one marker in its title row and one stop for screen readers. The title row states a confidence only when every fact of the station has that one; otherwise each fact names its own. A missing value says "Unavailable" once, with the reason under it. Opening a station lists the source, method, window and update time of each fact.
- Freshness is the page state's job: no closed row shows an age, and no age ticks.
- Advanced dashboard: four named controls (Metric view, Refresh, Sampling and units, Metrics and layout), one paper card per section with inset hairlines between its metrics (#499), recent events. The four controls are equally tall, with or without a value under their name. A row has the metric's name and value on one line and its evidence on the next: the confidence, or the reason a value is missing, and outside the compact view the source and window. A number that changes while it is read keeps a fixed column, so sampling never rewraps a row; unscaled numbers and large text put the value under the name. An open row lists source, method, window and "Updated · Just now / N minutes ago", and stays open while the list scrolls or samples. From 600 dp of page width two metrics share a row, never more. From 840 dp the evidence card has a column of its own beside them, and two share a row once each has 240 dp. Recent events are hairline rows in one card; severity is the label colour.
- Customize dashboard is a full-height sheet with two text tabs (owner decision, 2026-11-24). **Metrics** is an index: the search pill, then the eight sections folded into one paper card, each heading showing "shown / total". An open section lists its metrics in catalog order, one checkbox per row, and a pinned metric keeps a small pin; the last shown metric cannot be hidden. Search matches every word in a metric's name or its section's name and lists the results by section. Reset dashboard ends the tab. **Layout** lists the shown metrics in the dashboard's own groups, pinned first. Each row has a pin toggle (ink when off, Moss when on) and a 48 dp drag handle; each section heading has a handle too, and dragging one folds every group to its heading. Only the drop saves; TalkBack uses Move up and Move down.
- Ages never count seconds: under a minute is "Just now", then minutes, hours, days.

### Settings

Groups in this order: Playback output (Audio output row, which names the mode and says when the controls are not ready or strict output stopped; Pro features; Playback chain, which opens the evidence for this output, #495; last, the "Skip tracks Android can't decode" switch, #344), Library (in the GitHub build first the "Scan all storage" switch, #249: off by default; turning it on explains "All files access" before system settings opens, turning it off asks first; while Android withholds the permission the switch stays on, the text under it says so in the error colour, and a second row leads to the system page; then the Artist splitting switch; while it is on, Separators and Names kept whole, each edited in a dialog with one text field, #168), Privacy & data (Usage statistics, Export device report), Updates (GitHub builds), Application (About, Privacy policy, Open source licenses), Advanced (Output verification records), then one footer line. Group titles are sans; each group is one paper card. A switch's description says what both states do and stays short; it wraps and is never cut off. Audio output (#249), a page opened from that row and from Now's output-mode dialog, holds every output setting: Output mode (System / Strict USB, radio group; Direct USB output; Keep playing with the screen off), DSD gain (a switch, off by default, that shows a slider from +0.5 to +6.0 dB in 0.5 dB steps, drawn like the DAC volume bar) and DSD output sample rate (Fixed rate / Scale with DSD rate). Each rate option shows its conversions as a small table, DSD rates down and sample rate families across, filled from the conversion rule itself; a number never parts from its unit, and where three columns do not fit each DSD rate lists its families below it (#496). A radio mark or a checkbox, here and in the device report, is centred on the first line of its title. The Strict USB option says what it does and when it pauses; the switch below says what happens with tracks that can play but not strictly; which path strict output takes is in the Direct USB output explanation. When Strict USB is selected, a status box under the options says what happens next or why it stopped, never the option description again; after a trial ends it offers Pro features. The DSD groups stay adjustable in every mode, since both modes play converted DSD.

### About

Header, mark, one plain sentence about the app, a facts card (version, developer, license), and "Your data": what stays on the phone, no account, no backup, no move to a new phone, plus the privacy policy row.

### Pro features

A status card first: the state in the same words as the Settings row (Free in beta, 7-day trial, days left, Trial ended, Unlocked) and one sentence on what it means now. Then two groups like those of Settings, Included and Always free, and the trial and purchase terms as a muted note below them, left out once Pro is unlocked (#503). GitHub builds add buying and restoring (#277, 2026-12-18). An activation link opens a card at the top that asks for one confirmation, Confirm and unlock or Cancel, and the confirmation is the activation; a phone already unlocked with that purchase only says so. While Pro can be bought and no link waits for confirmation, a Buy button under the status card opens the website's purchase page; someone arriving with a link has bought already, so Confirm stays the one primary action. Above Restore purchase, whenever Buy is offered, How to buy and unlock lists three numbered steps in one card (pay on the purchase page; stay until the payment confirmation page, then tap Unlock in Vesqen there or scan its QR code with this phone; tap Confirm and unlock), so the way to unlock is known before paying; a note under the card points to Restore purchase for when that page never appears. Restore purchase comes last: the purchase email's link first, the backup code field folded under it. Once unlocked it becomes Purchase, with the code shown on request and Replace activation code folded the same way. After an unlock from a link the status card reads Unlocked and is announced (a free beta says so in a line instead); a line under it adds the activations left only when one or none remain. An unlock from the code field says so beside the field. Errors stay where the request started, in the card or beside the field.

### Sheets and dialogs

- Every sheet has its title at 22 sp on the left and a 48 dp Close on the right, whose icon ends on the page margin (`SheetHeading`). Track details keep a small label there, since the name of the track is the title.
- Track details keep the listening facts visible, in three groups in one card, music, audio format and file, set apart by a full-width hairline. Opened from Now, where Favorite would be the only button, a heart that shows the state sits beside Close and the facts come before the lyrics actions; opened from the Library, Play, Favorite and the queue actions come first. The title is never cut and its lines are balanced (#494). Full information, collapsed by default, reads the file when opened and shows audio facts and then tags, each row only with a value (#240). ReplayGain values are shown and not applied.
- Queue and track details are bottom sheets that wrap their content. Queue rows play on tap and mark the current track with a Moss dot. A long press lifts a row with a brief haptic, the row follows the finger, the others make room, and the list scrolls near its edges; the drop moves the entry (#211). Rows have no arrow buttons; TalkBack and other services use Move up and Move down actions.
- The queue's title shares its line with Clear queue and Close while it fits whole. Otherwise Clear queue moves to the line below, its label under the title (#165). The song count follows the title while it fits beside the buttons and otherwise has its own line (#35, #500).
- Clear queue takes one tap. A snackbar where the mini-player was then offers Undo, which puts back the queue, its current track, position and shuffled order, paused. Owner decision, 2026-10-29 (#165).
- Dialogs have the 16 dp corners of a card; every dialog uses `PaperDialog`. Bottom sheets keep Material's 28 dp at the top.
- Dialogs carry one primary action. The strict-output failure dialog appears only after a user action, never on a cold start.
- A stop the listener did not choose is explained by one app-level dialog on any screen (#344): a track Android can't decode or output, or a playback error. Title "Can't play this track", then the reason, naming the track when Android can't decode it. Next track is the primary action and plays; OK keeps playback stopped; a playback error adds Retry playback. While the auto-skip switch is off, a small note under an undecodable track's reason names it. Once per interruption; moving onto such a track while paused shows nothing until Play. Away from the app, a silent notification says the same and opens the app. Now has no problem banner.

### Empty, loading and error states

- Loading uses content-shaped rows, not a lone spinner.
- Empty states share one component: a title that names the situation, one or two sentences, and a button that leads on, such as Browse Library. Two buttons are equally wide. Without music access the library says nothing has been read yet ("No music yet"); with access and no files it says none were found. Never ask for a permission that is already granted.
- Errors say what failed, what is safe, and what to do; no raw exception text. Titles have no full stop.

## Navigation

- Compact windows: a 56 dp bar plus the system inset with Library, Now, Chain and Settings (#212, 60 dp before 1.2.0). The bar's colour continues under the system's gesture bar or buttons. Labels stay on one line and scale with system text up to 120 %, then stop growing so neither they nor the mark are cut off; every item keeps a 48 dp target. In every language a label's line is no taller than one of Instrument Sans (1.22 em), so the taller system fonts behind Chinese and Japanese labels do not push the mark out of the bar.
- Windows 600 dp and wider use a rail in the same order, 96 dp plus the inset of a cutout or system bar on its side. Its selected item looks like the bar's: ink, weight 600 and the Moss mark, without a filled pill. The page beside it does not leave that inset free again. Labels stay on one line and scale with system text up to 150 %, then stop growing so none of them wraps in any of the four languages. Owner decision, 2026-12-16; may be adjusted later.
- Now with a track yields both the bar and the rail. Chain is a tab; opened in context from Settings it shows a back arrow.
- Cold start opens Library.

## Motion

- Opening Now: 240 ms shared-axis rise from the mini-player; closing: 180 ms inverse, with the shell revealed in the last 108 ms.
- Secondary pages (Chain from Settings, About): 240 ms horizontal path; Back reverses it.
- State changes 180 ms, playback-order mode 160 ms, presses 120 ms. Album tint transitions 800 ms.
- Choosing a Library tab: the new list fades in and rises 8 dp over 450 ms. The old list gives way at once, so two long lists are never laid out together. A refresh, a sort or a search moves nothing.
- Opening a Chain station: its evidence fades in and drops 4 dp over 400 ms while its room unfolds. The station that closes folds in the same time, so the path glides.
- Reduced motion replaces all movement with an 80 ms crossfade, switches Library tabs directly and drops the play/pause cover scale. A long title in Now stays still and ends in an ellipsis.

## Copy

Vesqen's voice is plain, concrete and calm. It tells people what happened and what they can do, in the words they would use.

- **No slogans or aphorisms.** Describe what the app does ("plays the music stored on this phone"), not what it stands for.
- **No reflexive contrast frames** ("not X but Y", "不是……而是……"), no chains of negations, no hype words, and no em dashes in sentences.
- **One idea per sentence; no repeated sentence patterns** across a screen.
- **Jargon stays in the evidence layers.** Ordinary screens say "bit-perfect output", "the DAC", "the phone"; terms like mixer profile, PCM, Media3 or AudioTrack appear only where they label measured evidence (liner notes, Chain).
- **Name the real cause.** When strict output stops because the phone offers no bit-perfect path, say so; do not blame the DAC.
- **Titles have no full stop**; Chinese titles and buttons have no trailing punctuation. Chinese uses full-width punctuation and a space between Chinese and Latin text or numbers ("96 kHz", "Android 14 及以上").
- **Time:** live values show no age. Where an age matters it is "Just now" or whole minutes and up.
- **Chinese is written, not translated.** English is first-class too; each language reads naturally on its own.
- **Never claim more than the evidence.** Follow the evidence-state rules above.

### Terms

| English | 中文 |
| --- | --- |
| Library | 曲库 |
| Now | 正在播放 |
| Chain | 链路 |
| Liner notes | 链路注记 |
| Lyrics | 歌词 |
| Settings | 设置 |
| Favorites | 我的喜欢 |
| Playlists | 播放列表 |
| Queue | 队列 |
| System output | 系统输出 |
| Strict USB output | 严格 USB 输出 |
| Audio output | 音频输出 |
| Usage statistics | 使用统计 |
| Device report | 设备报告 |
| Open source licenses | 开源许可 |
| Pro features | 高级功能 |
| Advanced chain | 链路详情 |
| Advanced dashboard | 详细仪表盘 |
| Advanced (settings group) | 更多设置 |

In Chinese, 高级 (Traditional 進階) appears only in 高级功能, the paid tier, so free screens never read as paid (#161).

## Accessibility

- **Touch targets:** 48 dp minimum for every control, including overflow buttons in dense rows and each A–Z picker row.
- **Labels:** every control has a name TalkBack reads. A checkbox and its label are one toggleable control; icon buttons have content descriptions; state uses state descriptions ("Now playing", "Expanded") rather than colour. The current track's row says "Playing" or "Paused" itself: TalkBack skips a marker icon's description inside a merged row (2026-10-22, TalkBack 16).
- **Grouping:** a row reads as one unit (title, subtitle, value); custom actions cover reordering (Move up, Move down) instead of drag-only gestures.
- **Text scaling:** layouts hold at 100, 130, 150 and 200 % and at 320 dp width. Rules above say what changes: settings values move under titles above 130 %, navigation labels stop at 120 % in the bottom bar and 150 % in the rail, the mini-player drops the artist above 150 % and Previous on a narrow capsule, the A–Z strip becomes a picker above 120 %, the Library's notices wrap instead of ending in an ellipsis.
- **No mid-word breaks:** when a label would not fit, the layout moves it instead of breaking a word. Paired buttons sit side by side only while both labels fit and otherwise stack (`EqualButtons`); a note beside a value, such as the confidence in the liner notes, moves under the value; a count next to header buttons moves to its own line when they would squeeze it (Queue).
- **Contrast:** see the colour table; disabled controls may drop below 4.5:1, nothing else may.
- **Motion:** honour the system animation setting (reduced-motion fallbacks above).

## Do and don't

**Do**

- Keep the four tabs stable across themes and window sizes, and let Now take the window while it plays.
- Keep Moss scarce: actions, selection, the playing item and positive evidence.
- Rule rows with hairlines inside one paper card.
- Show evidence with its confidence and keep provenance one tap away.
- Use the Twin Paths mark inside the adaptive-icon safe zone, with its monochrome layer.

**Don't**

- Don't add feeds, recommendations, social features or ads.
- Don't imitate a recognisable streaming app.
- Don't use near-white blocks to separate rows, icons in tinted rounded squares, equal-size card grids, gradient text, side-stripe accents or card and dialog radii above 16 dp. The mini-player capsule is the one exception.
- Don't show live counters that tick every second.
- Don't use music notes, headphones, play triangles, vinyl, waveforms or checkmarks as the mark.
