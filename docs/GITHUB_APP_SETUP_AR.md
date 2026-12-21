# ربط GitHub App بتطبيق ChatGPT Native

هذه وثيقة الإعداد المعتمدة للمشروع. لا تضع GitHub App private key أو client secret أو PAT داخل APK أو مستودع Git.

## 1) إنشاء GitHub App

من GitHub:
Settings -> Developer settings -> GitHub Apps -> New GitHub App

اسم مقترح: ChatGPT Native Workspace

- Where can this GitHub App be installed? Only on this account.
- Enable Device Flow: ON.
- Request user authorization (OAuth) during installation: ON إذا كان الخيار متاحاً.
- Webhook: غير مطلوب للمرحلة الأولى.
- لا تطلب صلاحيات Organization أو Administration العامة.

## 2) صلاحيات المرحلة الأولى

Repository permissions:
- Metadata: Read-only
- Contents: Read and write
- Actions: Read and write
- Workflows: Read and write (إذا ظهرت منفصلة في صفحة الصلاحيات)
- Pull requests: Read and write
- Issues: Read and write

ابدأ بتثبيت التطبيق على "Only select repositories"، وحدد مستودع الاختبار فقط. يمكن توسيع الاختيار لاحقاً من إعدادات تثبيت التطبيق في GitHub.

## 3) بيانات نحتاجها بعد الإنشاء

- Client ID: يمكن وضعه في إعدادات التطبيق؛ ليس سراً.
- App ID: للتوثيق والإدارة.
- Installation ID: يُكتشف بعد التثبيت.
- لا ترسل Private key أو أي access token في المحادثة.

## 4) نموذج الأمان

هناك حدّان مستقلان:
1. GitHub installation repository selection: يحدد ما يستطيع GitHub App الوصول إليه فعلياً.
2. قائمة السماح المحلية داخل التطبيق: تسمح للوكيل فقط بالمستودعات التي فعّلها المستخدم داخل التطبيق.

قائمة التطبيق لا توسّع صلاحيات GitHub. عزل مستودع من GitHub installation settings هو العزل الأقوى، بينما تعطيل الوكيل أو إزالة المستودع من قائمة السماح يمنع عمليات الوكيل من داخل التطبيق.

## 5) ملاحظة على التنفيذ

يجب استخدام GitHub App user access token/device flow، مع حفظ access/refresh tokens مشفرة عبر Android Keystore وتجديدها عند الانتهاء. لا تُنشئ installation token من داخل APK لأن ذلك يتطلب App private key؛ لا يجوز تضمين هذا المفتاح في التطبيق.

## 6) اختبار القبول

- ربط GitHub من الهاتف.
- عرض المستودعات التي يسمح بها التثبيت.
- اختيار مستودع واحد وتفعيله للوكيل.
- رفض أي عملية على مستودع غير مسموح.
- عزل المستودع ثم التأكد من رفض القراءة والكتابة.
- إنشاء فرع تجريبي وملف تجريبي، ثم تشغيل workflow وجلب artifact.
- التأكد من عدم ظهور أي token في السجلات.
