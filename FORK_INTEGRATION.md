# Integration notes: Messages, Phone, progressive blur

New files (no existing file was edited):
`ProgressiveBlurView.java`, `MsgCfg.java` (MsgCfg, MsgUi, AvatarView, MsgIcon, MsgApi, MsgSettings),
`LumenMessagesActivity.java`, `LumenPhoneActivity.java`, `supabase/lumen_messages.sql`.

## AndroidManifest.xml

Permissions (CAMERA/INTERNET/WRITE_EXTERNAL_STORAGE already exist):

```xml
<uses-permission android:name="android.permission.READ_CONTACTS" />
<uses-permission android:name="android.permission.READ_CALL_LOG" />
<uses-permission android:name="android.permission.CALL_PHONE" />
```

Activities (inside `<application>`):

```xml
<activity
    android:name=".LumenPhoneActivity"
    android:exported="true"
    android:label="Phone"
    android:screenOrientation="portrait"
    android:theme="@style/AppTheme">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
    <intent-filter>
        <action android:name="android.intent.action.DIAL" />
        <category android:name="android.intent.category.DEFAULT" />
        <data android:scheme="tel" />
    </intent-filter>
</activity>

<activity
    android:name=".LumenMessagesActivity"
    android:exported="true"
    android:label="Messages"
    android:launchMode="singleTop"
    android:screenOrientation="portrait"
    android:theme="@style/AppTheme"
    android:windowSoftInputMode="adjustResize">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
    <!-- share text/files from other apps into a conversation -->
    <intent-filter>
        <action android:name="android.intent.action.SEND" />
        <category android:name="android.intent.category.DEFAULT" />
        <data android:mimeType="text/*" />
        <data android:mimeType="*/*" />
    </intent-filter>
</activity>
```

`BuiltinIcons` already maps `LumenPhoneActivity` / `LumenMessagesActivity` to icons.

## Settings row (LauncherSettingsActivity)

Inside whichever group you build (a `LinearLayout` made by `Ui.group`):

```java
MsgSettings.addRows(this, group, new Runnable() { @Override public void run() { render(); } });
```

(Replace `render()` with your rebuild method.) Messages also opens the same account sheet itself on first run.

## Backend

Run `supabase/lumen_messages.sql` once in the Supabase SQL editor. In the app, enter Project URL (https) and the
anon/publishable key plus a handle. Everyone who should chat uses the same project. Uses polling (3 s in a thread,
10 s on the list); no websocket. Files up to 12 MB.

## Notes

- Screens call `MsgUi.topInset/botInset`: they only pad for the status/nav bar when the window really draws under
  them (FLAG_FULLSCREEN / translucent flags), so they work both before and after the status-bar rework.
- `ProgressiveBlurView` usage: `v.setTarget(scrollingContainer); v.setStrips(topPx, bottomPx);` then add headers/bars
  as later children so they draw above the blur.
- Review pass done: PATCH is avoided (KitKat HttpURLConnection lacks it; read-marking uses an RPC), no API>19
  calls except permission APIs guarded by SDK_INT>=23, all captured locals are final.
