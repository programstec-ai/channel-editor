# channel-editor

محرر قنوات أجهزة استقبال iCon Iron Pro (وأجهزة مشابهة): يفتح ملف القنوات، ويعرض القنوات والترددات مع فلترة بالقمر والتردد والمفتوح/المشفّر، ويعدّل ويحفظ، وفيه عرض مباشر لصورة الريسيفر على الشبكة المحلية.

## البناء

مشروع أندرويد بسيط بدون أي مكتبات خارجية (كود جافا + موارد). بيتبني بأدوات الأندرويد الرسمية من غير Gradle:

```
aapt2 compile --dir res -o res.zip
aapt2 link -o base.apk -I android.jar --manifest AndroidManifest.xml --java gen res.zip
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath android.jar -d classes gen/**/R.java src/**/*.java
d8 --min-api 24 --lib android.jar --output dex classes/**/*.class
# ضع classes.dex داخل base.apk ثم zipalign و apksigner
```

أو ضع `build.gradle` حول المجلد وافتحه في Android Studio.

## ملاحظات

- العرض المباشر يعمل على الشبكة المحلية فقط: UPnP على البورت 49152، والفيديو H.264 على UDP 8888، والصوت AAC على UDP 8890.
- البرنامج لا يعدّل ملف القنوات إلا لما تطلب منه ذلك صراحةً.
- لا يوجد في هذا المستودع أي مفتاح توقيع أو نسخة مبنية.
