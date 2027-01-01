# BanglaBeam (`com.banglabeam.tv`)

Android ও Android TV-এর জন্য তৈরি আধুনিক **Kotlin + AndroidX Media3** স্ট্রিমিং প্লেয়ার। কোনো Firebase বা পেইড সার্ভার ছাড়াই সম্পূর্ণ **GitHub Pages + GitHub Actions + GitHub Releases** দিয়ে চলে।

**ভার্সন:** v1.0.0 (`versionCode = 1`)

---

## প্রধান ফিচার

- উপরে কালারফুল গ্রেডিয়েন্ট **`BanglaBeam`** টাইটেল, ছোট ও পরিষ্কার Refresh/Search বাটন এবং মসৃণ **অ্যানিমেটেড Search** বার।
- নিচে ফিক্সড **16:9 ভিডিও প্লেয়ার** (নিচের কোণা রাউন্ডেড) — মাঝখানে **Play/Pause**, নিচে **Mute/Unmute**, **Progress Bar / LIVE ব্যাজ**, **Fullscreen** এবং কন্ট্রোল লুকানো অবস্থায় দ্রুত ফুলস্ক্রিন বাটন।
- **Fullscreen** চাপলে **Landscape** মোডে ওপেন হয় ও বাম পাশে **Back** বাটন দেখায়।
- হরাইজন্টাল স্ক্রলযোগ্য **ক্যাটাগরি বার** (`General`, `Movies`, `Music`, `Sports`, `News`, `Kids`, `Islamic`, `Documentary`, `Others`, `All`) — প্রতিটি চিপে চ্যানেল সংখ্যা ব্যাজ ও ডান পাশে স্ক্রল ফেড।
- **৪ কলামের চ্যানেল গ্রিড** — ইউনিফর্ম লোগো বক্স, উজ্জ্বল চ্যানেল নাম, চলমান চ্যানেলে `LIVE` ব্যাজ এবং অফলাইন চ্যানেলে pill ব্যাজ ও ডিম করা কার্ড।
- প্রতিটি কার্ডের কোণায় **♥ ফেভারিট শর্টকাট**; লং-প্রেসেও ফেভারিট টগল হয়।
- **Bottom Navigation Bar**: `Home`, `Recents`, `Favourites`, `Menu` — উপরে ডিভাইডার ও সক্রিয় ট্যাবে সফট পিল হাইলাইট।
- অ্যাপ খুললেই ডিফল্ট ক্যাটাগরি সিলেক্ট হয়ে প্রথম চ্যানেল **অটোমেটিক প্লে** হয়।
- **ETag + অফলাইন ক্যাশ**, **Coil** ইমেজ লোডিং, **Exponential Backoff** রিট্রাই, **PiP মোড**, **বাংলা / English** ভাষা পরিবর্তন, এবং **R8 Release** বিল্ড।
- Android TV-তে বড় কার্ডভিত্তিক D-pad/রিমোট-ফ্রেন্ডলি UI, `LIVE`/অফলাইন ব্যাজ ও ফেভারিট স্টেট।

---

## মোবাইল Chrome দিয়ে চালু করার নিয়ম (কম্পিউটার লাগবে না!)

### ধাপ ১: GitHub রিপোজিটরি তৈরি
1. Chrome-এ [github.com](https://github.com) খুলে লগইন করুন।
2. নতুন **Public** রিপোজিটরি তৈরি করুন (নাম দিন: `BanglaBeam`)।
3. প্রজেক্টের ফাইলগুলো আপলোড করুন (**Desktop site** অন করে `Add file → Upload files` অথবা URL-এ `github.com` এর বদলে `github.dev` লিখে VS Code ওয়েব এডিটর ব্যবহার করতে পারেন)।

### ধাপ ২: এন্ডপয়েন্ট কনফিগারেশন যাচাই করুন
`app/src/main/java/com/banglabeam/tv/AppConfig.kt` এবং `docs/config.json`-এ `nahidhas1` ইউজারনেম ও `BanglaBeam` রিপোজিটরি সেট করা আছে। নিজের ফর্কে ব্যবহার করতে চাইলে এই দুটি ফাইলে নিজের GitHub Pages URL বসান।

### ধাপ ৩: GitHub Pages চালু করুন
1. রিপোজিটরির **Settings → Pages**-এ যান।
2. **Source**: `Deploy from a branch`
3. **Branch**: `main` এবং ফোল্ডার: `/docs` সিলেক্ট করে **Save** করুন।
4. ১-২ মিনিট পর আপনার কনফিগ লাইভ হবে:
   `https://<username>.github.io/BanglaBeam/config.json`

### ধাপ ৪: APK বিল্ড ও ডাউনলোড (GitHub Actions)
1. কোনো ফাইল কমিট করলেই **Actions** ট্যাবে `Build BanglaBeam APK` অটোমেটিক চলবে (৩-৬ মিনিট লাগে)।
2. বিল্ড শেষ হলে **Actions → সর্বশেষ Run → Artifacts → `BanglaBeam-APK`** ডাউনলোড করে ফোনে ইনস্টল করুন।

### ধাপ ৫: চ্যানেল ও নোটিশ পরিবর্তন
- চ্যানেল লিস্ট আপডেট করতে GitHub থেকে `docs/channels.json` এডিট করে **Commit** করুন (প্রতিটি চ্যানেলে স্থিতিশীল `id` রাখুন; অফলাইন স্ট্যাটাস `docs/status.json`-এ সেই আইডি ব্যবহার করে)।
- নোটিশ কার্ড, অ্যাপ অন/অফ বা ভার্সন আপডেট করতে `docs/config.json` এডিট করে **Commit** করুন (`app/build.gradle.kts`-এর ভার্সনের সাথে মিল রাখুন)।
- `python3 scripts/validate_data.py` চালিয়ে ডেটা ও ভার্সন সিঙ্ক যাচাই করুন; CI-তেও এটি চলে।
- কেবল নিজস্ব বা অনুমোদিত HTTPS স্ট্রিম লিংক ব্যবহার করুন; HTTP হোস্ট `network_security_config.xml`-এ হোয়াইটলিস্ট করতে হবে।

### ধাপ ৬ (ঐচ্ছিক): নিজস্ব Release Keystore দিয়ে সাইন করা
> সতর্কতা: কখনোই অজানা অনলাইন সাইটে Keystore বানাবেন না এবং রিপোজিটরিতে `.jks` বা পাসওয়ার্ড আপলোড করবেন না।

নিরাপদ টার্মিনালে (`Google Cloud Shell` বা Termux) তৈরি করুন:
```bash
keytool -genkeypair -v -keystore release.jks -alias banglabeam -keyalg RSA -keysize 2048 -validity 10000
base64 -w 0 release.jks
```
এরপর GitHub-এর **Settings → Secrets and variables → Actions**-এ নিচের ৪টি Secret যোগ করুন:
- `KEYSTORE_BASE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS` (`banglabeam`)
- `KEY_PASSWORD`

এরপর `v1.0.0` ট্যাগ দিলে GitHub Actions স্বয়ংক্রিয়ভাবে **Signed Release APK** বানিয়ে **Releases** পেজে পাবলিশ করবে।
