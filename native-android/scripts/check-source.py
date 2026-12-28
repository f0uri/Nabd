"""Fast PR invariants. Source checks are not Android execution proof."""
from pathlib import Path
root=Path('native-android')
manifest=(root/'app/src/main/AndroidManifest.xml').read_text()
import re
assert 'REQUEST_INSTALL_PACKAGES' in manifest and 'FileProvider' in manifest
# A line a comment swallows makes every device test silently disappear.
gradle=(root/'app/build.gradle.kts').read_text()
assert re.search(r'^\s*testInstrumentationRunner = "androidx\.test\.runner\.AndroidJUnitRunner"', gradle, re.M), 'testInstrumentationRunner is missing or commented out'
assert 'android:allowBackup="false"' in manifest
code='\n'.join(p.read_text() for p in (root/'app/src/main/java').rglob('*.kt'))
for forbidden in ('ReactActivity','ReactNativeHost','AuthMascot','window.open','sites.google.com'):
    assert forbidden not in code, 'Legacy runtime, mascot or sample redirect introduced'
# The official Instagram embed is the one WebView of the app and it lives in ui/Reels.kt only.
webviews = [p for p in (root/'app/src/main/java').rglob('*.kt') if 'android.webkit.WebView' in p.read_text()]
# Two WebViews, both named: the Instagram embed player, and the one-time Pinterest
# sign-in sheet. A third one has to be argued for here, not slipped in.
assert all(p.name in ('Reels.kt', 'PinSignIn.kt') for p in webviews), 'A WebView was added outside the two named screens'
reels = root/'app/src/main/java/app/nabd/nativeapp/ui/Reels.kt'
assert 'instagram.com/reel/' in (root/'app/src/main/java/app/nabd/nativeapp/data/Reels.kt').read_text(), 'Instagram embed url missing'
assert 'reelEmbedUrl(ref.id)' in reels.read_text(), 'The player must load the official Instagram embed'
assert 'shouldOverrideUrlLoading' in reels.read_text(), 'The embed player must never hand a link to a browser'
# The two embed players are locked in: every setting the official pages need must
# stay, and no custom user agent may ever come back and break them again.
player = reels.read_text()
for required in ('setAcceptCookie(true)','setAcceptThirdPartyCookies','LAYER_TYPE_HARDWARE','useWideViewPort = true',
                 'loadWithOverviewMode = true','databaseEnabled = true','domStorageEnabled = true','mediaPlaybackRequiresUserGesture = false'):
    assert required in player, 'The embed players regressed: ' + required
assert 'userAgentString' not in player, 'A custom user agent breaks the official embeds'
for domain in ('instagram.com','.instagram.com','.cdninstagram.com','.fbcdn.net','tiktok.com/embed/v2/',
               '.tiktokcdn.com','.tiktokv.com','oembed'):
    assert domain in player or domain in code, 'The embed players lost a domain: ' + domain
assert 'delay(8000)' in player and 'تعذر تشغيل هذا الريلز' in player, 'The embed timeout is part of the contract'
assert 'تعذر تشغيل هذا الفيديو' in player, 'The TikTok card must say when it cannot play'
# Nothing heavy is written inside the vault again: a picture or a recording is a
# Telegram document of its own, and the vault keeps a preview and the file id.
for writer in ('data/NabdRepository.kt', 'data/SocialActions.kt'):
    written = (root / 'app/src/main/java/app/nabd/nativeapp' / writer).read_text()
    for forbidden in ('put("uri", image', 'put("image", image', 'put("uri", uri', 'put("avatarUrl", avatar'):
        assert forbidden not in written, 'Media is written inside the vault again: ' + forbidden
assert 'MediaFiles.spill(' in code, 'Every write must empty the vault when it no longer fits'
# The reels feed is read from the public hashtag endpoints: no key, no account, no seed file.
assert 'challenge/posts' in code and 'challenge/search' in code and 'www.tikwm.com' in code, 'The reels source is not the hashtag feed'
assert not (root/'app/src/main/assets/reels-seed.json').exists(), 'The curated seed file is gone: the feed is live'
# The Instagram source is the logged-out popular feed: a guest session and one persisted query.
assert 'xig_logged_out_popular_search_media_info' in code, 'The Instagram popular query is missing'
assert '27319959457629526' in code, 'The Instagram persisted query id is missing'
assert 'sec-fetch-site' in code.lower() and '/popular/' in code, 'The Instagram request contract lost a required part'
assert not __import__('re').search(r'pixabay\.com/api/videos/\?key=[A-Za-z0-9]', code), 'A Pixabay key was committed'
for required in ('getPackageArchiveInfo','apkContentsSigners','MessageDigest','getUriForFile','canRequestPackageInstalls','withContext(Dispatchers.IO)','TELEGRAM_CONFLICT','OPEN_READONLY'):
    assert required in code, required
assert 'installIntent' in code and 'currentCoroutineContext().ensureActive()' in code
assert 'passwordHash' in code and '210000' in code
print('Native migration and update source invariants passed (not a device test).')
