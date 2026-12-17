# blueMail for Android

An Android offline mail reader for BBS mail packets, written in Kotlin and Jetpack Compose.
The packet formats follow the C++ blueMail drivers in `../bluemail/driver`, which were used as the spec.

## Features
- **Formats:** QWK, QWKE (long To/From/Subject, area flags, alias) and Blue Wave v3, for both reading and replies.
  The reply files are `.REP` for QWK and `.NEW` (containing a `.UPL`, plus a `.UPI` for older doors) for Blue Wave.
- **Transfer:** FTP, FTPS (explicit), or implicit TLS. The port is configurable, and you can choose passive or active mode and a remote folder.
  A sync first uploads waiting replies and then downloads the new packet. The packet name can use wildcards (`*.qwk`), or be an exact name for BBSes that build the packet on request and don't list it.
- **Message database:** every downloaded message goes into a database on the phone, so it stays after you read it. You can search it and reply to it later. Read messages are deleted after a time you choose, counted from download (Settings → Keep read messages, with a per-BBS override in Edit BBS; 1 week to 1 year, or forever). Unread messages are never deleted automatically. Packet files are deleted on the same schedule, and can be shared from the packets menu until then.
- **Search:** searches every stored message by area/echo name, subject, sender or recipient, node number (e.g. 1:3634/12, including origin lines) and message text.
  Replies wait in the Outbox until the next sync. Passwords are encrypted with an Android Keystore key.
- **UI:** Material 3 Expressive, with:
  - Dynamic color and the expressive motion scheme
  - Split button (Sync), connected button groups (filters, FTP security), segmented lists and a floating toolbar with a FAB (reader)
  - A search field built into the app bar
  - Shape-morph icons and loading indicators
  - Adaptive list-detail-extra layout (areas, messages, reader) for phones, foldables and tablets
  - Edge-to-edge drawing and predictive back

- **ANSI:** messages and bulletins with ANSI codes are drawn on an 80-column terminal grid with colors, cursor movement and block art. Replies quote the text without the codes.
- **Reader:** swipe left or right to move to the next or previous message.

- **Auto-sync:** each BBS can sync in the background every N minutes, hours or days (minimum 15 minutes). New mail posts a notification, and tapping it opens that BBS.
- **Unsent replies:** leaving a BBS or exiting the app with replies in the Outbox asks whether to send them. Sending runs in the background.
- **Tasker:** use the plugin action *blueMail Sync* (Plugin → blueMail). Choose Sync, Download or Send replies, for one BBS or all of them.
  Tasker waits until the sync finishes and gets `%bm_new`, `%bm_personal`, `%bm_sent` and `%bm_result`. It's built on joaoapps' Tasker Plugin Library.
- **Netmail:** with Mystic's QWKE, netmail arrives with the sender's name and address (for example AREAFIX@705:1/1). Replies go back to that address, written as Name@zone:net/node in the To field the way Mystic expects. The BBS decides whether your real name or your handle goes in From. Other doors use blueMail's "@address" subject. Mystic only includes netmail bases in QWKE packets, so turn QWKE on for your account.
- **Nodelists:** under Edit BBS → Nodelists, list the nodelists in the BBS's FTP file areas, one per line, as folder/file with wildcards (for example `FSX_NODE/FSXNET.Z*`). ZIPped or plain lists both work. They are fetched during a sync once a week, or right away with *Update nodelists now*. In a netmail reply, the search button next to the address finds a system by sysop, BBS name, place or address and fills in the name and address.

## Build
```
cd android
./gradlew assembleRelease      # signed only if keystore.properties exists
./gradlew testDebugUnitTest    # packet tests, screenshot tests (build/shots)
```
For the FTP end-to-end test, set `BLUEMAIL_FTP_PORT` and `BLUEMAIL_FTP_ROOT`; it needs a server with the user `ray` and the password `secret`.

## Not yet
- SOUP, OMEN and Hippo packets
- ARJ and LHA archives (only ZIP is supported)
- Adding and dropping areas offline
- Taglines

