# Google Drive ব্যাকআপ সেটআপ (v10_12-18.0.2)

- Package name: `com.studytracker.hasib`
- Debug keystore (GitHub Actions এ একই থাকে, কারণ `debug.keystore` এখন repo তে যাবে)
  - SHA-1: `3F:16:6F:5C:8B:8A:B4:9B:71:18:15:6E:E6:94:C1:DF:7A:7A:5C:E1`

Google Cloud Console এ:
1. Google Drive API Enable করুন।
2. OAuth consent screen এ scope `.../auth/drive.file` যোগ করুন, আপনার Gmail কে Test user দিন।
3. Credentials → OAuth client ID → **Android**: Package name `com.studytracker.hasib` + উপরের SHA-1।
4. অ্যাপে: সেটিংস → ব্যাকআপ ট্যাব → Google Drive ব্যাকআপ।

ফাইল নাম: `Study_Tracker_v1.json`, `_v2.json` ... (Drive এ "Study Tracker" ফোল্ডারে)।
কানেক্ট এরর কোড ১০ মানে package name / SHA-1 মেলেনি।
