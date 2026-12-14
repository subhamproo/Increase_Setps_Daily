# Step Restore 9282 — Android source project

এই প্রজেক্টটি আপনার দেওয়া Google Takeout JSON ব্যাকআপ থেকে ৯ ডিসেম্বর ২০২৬-এর ২৩০টি আসল সময়ভিত্তিক Step entry (মোট ৯,২৮২ steps) Health Connect-এ পুনরায় লেখার জন্য তৈরি।

## গুরুত্বপূর্ণ সীমাবদ্ধতা

- Health Connect-এ নতুন রেকর্ডগুলো `Step Restore 9282` অ্যাপের Data Origin হিসেবে থাকবে এবং `manual entry` হিসেবে চিহ্নিত হবে। Android অন্য অ্যাপের package/source impersonate করতে দেয় না; এই অ্যাপ Google Fit বা Realme sensor সেজে ডেটা লিখবে না।
- Original start/end timestamp, timezone offset এবং প্রতিটি entry-র step count রাখা হয়।
- Stable clientRecordId ব্যবহার করা হয়েছে, যাতে একই ব্যাকআপ পুনরায় চালালে একই record ID upsert হয়; duplicate তৈরির ঝুঁকি কমে।
- Google Fit Health Connect থেকে এই ডেটা পড়বে কি না এবং Aditya Birla Activ Health Active Day হিসেবে গ্রহণ করবে কি না—কোনোটিই নিশ্চিত নয়। Manual/imported data প্রত্যাখ্যান করা হতে পারে।
- ব্যাকআপে মোট ৯,২৮২ steps আছে, ১০,০০০ নয়। অনুপস্থিত steps বানিয়ে যোগ করা হয় না।

## APK build (Linux / Android Studio)

### Linux terminal

1. Install Android Studio and Android SDK Platform 36 (SDK Manager থেকে)।
2. Install JDK 17 and Gradle 8.13.
3. Set `ANDROID_HOME` to your SDK path (usually `~/Android/Sdk`).
4. Open a terminal in this project folder and run:

```bash
chmod +x build-apk.sh
./build-apk.sh
```

The script creates `local.properties`, generates the Gradle 8.13 wrapper if needed, builds the debug APK, and copies it to `StepRestore9282-debug.apk`.

### Android Studio (Linux)

Open this project folder in Android Studio, allow Gradle Sync, then select **Build → Build Bundle(s) / APK(s) → Build APK(s)**. The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## APK build (Windows / Android Studio)

1. Android Studio-তে এই project folder খুলুন।
2. Android SDK Platform 36 এবং JDK 17 ইনস্টল/নির্বাচিত রাখুন।
3. Gradle sync সম্পূর্ণ হতে দিন (প্রথমবার internet লাগবে dependency download-এর জন্য)।
4. Build → Build Bundle(s) / APK(s) → Build APK(s) নির্বাচন করুন।
5. APK পাবেন `app/build/outputs/apk/debug/app-debug.apk`-এ।

অথবা Android Studio Terminal-এ:

```powershell
.\gradlew.bat assembleDebug
```

যদি Gradle wrapper তৈরি করা না থাকে, Android Studio-র Gradle Sync-এ wrapper তৈরি/ব্যবহার করুন অথবা Android Studio-র Build APK menu ব্যবহার করুন।

## ফোনে ব্যবহার

1. APK install করুন।
2. Step Restore 9282 খুলুন।
3. `Grant Health Connect access` চাপুন; Read steps এবং Write steps অনুমতি দিন।
4. `Restore 230 records` চাপুন।
5. শেষে `Verify restored records` চাপুন।
6. Health Connect → Data and access → Activity → Steps-এ গিয়ে Step Restore 9282 source দেখুন।
7. এরপর Google Fit-এ Health Connect sync settings পরীক্ষা করুন। Google Fit-এ ৯,২৮২ দেখাবে—এমন নিশ্চয়তা নেই।

## Windows build script

প্রজেক্ট ফোল্ডারে PowerShell খুলে চালান:

```powershell
.\build-apk.ps1
```

স্ক্রিপ্টটি `D:\Softwares\SDK\Android\sdk`-কে default Android SDK path ধরে (আপনার SDK অন্য জায়গায় হলে `ANDROID_HOME` সেট করুন), Gradle 8.13 wrapper তৈরি করে এবং debug APK build করে। Gradle 8.13 ও JDK 17 আগে ইনস্টল থাকতে হবে।
