# BanglaBeam 📺

Android ও Android TV-এর জন্য তৈরি আধুনিক লাইভ TV স্ট্রিমিং অ্যাপ (Kotlin + AndroidX Media3)।

## ⬇️ APK ডাউনলোড করুন

<div align="center">

### 👉 [সর্বশেষ ভার্সন ডাউনলোড করুন](https://github.com/nahidhas1/BanglaBeam/releases/latest)

**সরাসরি APK:** [BanglaBeam-release.apk](https://github.com/nahidhas1/BanglaBeam/releases/latest/download/BanglaBeam-release.apk)

[সব Release](https://github.com/nahidhas1/BanglaBeam/releases) · [GitHub Pages](https://nahidhas1.github.io/BanglaBeam/)

</div>

> **সিস্টেম রিকোয়ারমেন্ট:** Android 7.0 (API 24) বা নতুন — ফোন ও Android TV দুটোতেই চলে।
> **ভার্সন:** v1.0.0 (`versionCode = 1`)

## 🆕 v1.0.0-এ যা আছে

- **আধুনিক চ্যানেল কার্ড:** সব লোগো একই ফিক্সড-সাইজ বক্স, রাউন্ডেড কর্নার ও ইউনিফর্ম ব্যাকগ্রাউন্ডে; চ্যানেলের নাম উজ্জ্বল সাদা রঙে।
- **LIVE ও অফলাইন ব্যাজ:** চলমান চ্যানেলে কার্ডের কোণায় `LIVE` ব্যাজ, অফলাইন চ্যানেলে pill-shaped ব্যাজ ও কার্ড ডিম করা।
- **ফেভারিট শর্টকাট:** প্রতিটি চ্যানেল কার্ডের কোণার ♥ বাটনে ট্যাপ করেই ফেভারিটে যোগ/বিয়োগ।
- **উন্নত প্লেয়ার:** নিচের কোণা রাউন্ডেড, নিচে সূক্ষ্ম লাইভ ইন্ডিকেটর, কন্ট্রোল লুকানো থাকলে দ্রুত ফুলস্ক্রিন বাটন, এবং অটো-হাইড কন্ট্রোল।
- **ক্যাটাগরি বার:** চ্যানেল সংখ্যা আলাদা ব্যাজে, ডান পাশে স্ক্রল করার ফেড ইন্ডিকেটর, এবং প্লেয়ারের নিচে আরামদায়ক স্পেসিং।
- **অ্যানিমেটেড সার্চ:** সার্চ আইকনে ট্যাপ করলে ব্র্যান্ড হেডারের জায়গায় মসৃণভাবে সার্চ বার আসে।
- **Bottom Navigation:** উপরে ডিভাইডার/শ্যাডো এবং সক্রিয় ট্যাবে সফট পিল হাইলাইট।
- **Android TV UI:** বড় কার্ডে একই রকম `LIVE`/অফলাইন ব্যাজ, ফেভারিট ও প্লেয়ার স্টেট।
- **দৃঢ় প্লেব্যাক:** Media3 প্লেয়ার, এক্সপোনেনশিয়াল ব্যাকঅফ রিট্রাই, মৃত চ্যানেল অটো-স্কিপ, PiP, বাংলা/English ভাষা, অফলাইন ক্যাশ ও Coil ইমেজ ক্যাশ।
- **ডাইনামিক ডেটা:** চ্যানেল তালিকা, অফলাইন স্ট্যাটাস ও নোটিশ GitHub Pages থেকে অ্যাপ আপডেট ছাড়াই আপডেট হয়।

## প্রধান ফিচার

- কালারফুল গ্রেডিয়েন্ট টাইটেল, অ্যানিমেটেড **Search** এবং স্ক্রলযোগ্য **ক্যাটাগরি বার** (`General`, `Movies`, `Music`, `Sports`, `News`, `Kids`, `Islamic`, `Documentary`, `Others`, `All`)।
- নিচে ফিক্সড **16:9 ভিডিও প্লেয়ার** — Play/Pause, Mute/Unmute, Progress Bar/LIVE ব্যাজ, Fullscreen (Landscape), Aspect Ratio ও Captions।
- **৪ কলামের চ্যানেল গ্রিড** — লোগো ও নামসহ কার্ড, ♥ বাটন বা লং-প্রেসে ফেভারিট।
- **Bottom Navigation:** `Home`, `Recents`, `Favourites`, `Menu`।
- অ্যাপ খুললেই প্রথম চ্যানেল **অটোমেটিক প্লে**; মৃত চ্যানেল স্বয়ংক্রিয় স্কিপ।
- **ETag + অফলাইন ক্যাশ**, Coil ইমেজ লোডিং, Exponential Backoff রিট্রাই, **PiP মোড**, **বাংলা / English** ভাষা, R8 Release বিল্ড।
- চ্যানেল লিস্ট ও নোটিশ আপডেট হয় GitHub Pages থেকে — অ্যাপ আপডেট ছাড়াই।

## কীভাবে কাজ করে

কোনো Firebase বা পেইড সার্ভার নেই — সবকিছু চলে **GitHub Pages + GitHub Actions + GitHub Releases** দিয়ে:
- কনফিগ: <https://nahidhas1.github.io/BanglaBeam/config.json>
- চ্যানেল: <https://nahidhas1.github.io/BanglaBeam/channels.json>

ডেভেলপারদের জন্য বিস্তারিত নির্দেশনা (Pages চালু, Actions বিল্ড, নিজস্ব keystore): [README_BN.md](README_BN.md)

## নোট

- শুধু নিজস্ব বা অনুমোদিত HTTPS স্ট্রিম লিংক ব্যবহার করুন।
- ডাউনলোড পেজ: <https://nahidhas1.github.io/BanglaBeam/>
