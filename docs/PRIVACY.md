# HatchTracker — Privacy / الخصوصية
Effective: 1 December 2026 · Version 1.0.0

## العربية
HatchTracker أداة لإدارة سجلات التحصين والتقارير. يمكن استخدامها محليًا دون حساب Google.
- سجلات العمل والعملاء والصور والمرفقات والملفات الشخصية المهنية تُحفظ على الجهاز وفي المجلدات التي تختارها. لا تُرفع إلى قاعدة بيانات إدارة AppCore. قد يقوم مزود التخزين الذي تختاره، مثل Google Drive عبر منتقي ملفات Android، بمزامنتها وفق إعداداته وسياساته. نجاح الحفظ لدى المزود ليس إثباتًا لوصول الملف إلى السحابة.
- عند اختيار تسجيل الدخول عبر Google والموافقة على التنويه، يستخدم التطبيق Firebase Authentication للتحقق من الهوية. يُسجل الاسم والبريد الموثقان ورقم الإصدار والمنصة وتاريخ أول وآخر تسجيل لدى إدارة التطبيق فقط. لا يطلب التطبيق صلاحيات قراءة Gmail أو محتوى Drive من خلال تسجيل الدخول، ولا يرسل رموز المصادقة إلى سجل الإدارة. تغيير الحساب لا ينقل مساحة العمل تلقائيًا.
- تسجل خدمة AppCore معرّف تثبيت مجهول والمنصة ورقم الإصدار ووقت آخر اتصال لدعم إدارة الأجهزة والتحديثات. عند السماح بالإشعارات، يستخدم Firebase Cloud Messaging رمز اشتراك لإرسال الإشعارات؛ يمكن إيقافها من التطبيق أو إعدادات Android. يقرأ التطبيق سياسات التحديث والصيانة والإعلانات الداخلية. لا يتضمن نطاق HatchTracker الحالي إحصائيات الاستخدام أو تتبع الأداء أو Crashlytics.
- يمكن حذف سجل الحساب الإداري من إعدادات الحساب؛ لا يحذف هذا بيانات العمل أو حساب Google. إعادة تسجيل الدخول بموافقة جديدة قد تنشئ سجلًا جديدًا. إلغاء الإشعارات يطلب إلغاء الاشتراك عند توفر الاتصال. يمكنك إدارة النسخ والملفات التي أنشأتها عبر مزود التخزين؛ حذف التطبيق قد يحذف البيانات المحلية، لذا احتفظ بنسخة احتياطية مستقلة قبل الحذف. لاستفسارات الخصوصية أو حذف بيانات إدارية أخرى، تواصل مع مسؤول التطبيق عبر قناة الدعم التي تسلمتها معه، دون نشر بيانات شخصية في مكان عام.
- خدمات Google وFirebase ومزود التخزين المختار تطبق سياسات الخصوصية الخاصة بها. لا تُطلب منك مشاركة كلمة مرور Google أو مفتاح توقيع التطبيق.

## English
HatchTracker manages vaccination records and reports and can be used locally without Google sign-in.
- Work records, customer information, photos, attachments and optional professional profile data are stored on the device and in the folders you select. These records are not uploaded to the AppCore administration database. A selected document provider, including Google Drive through Android's file picker, may synchronize them under its own settings and policies. A provider write is not proof of cloud delivery.
- Optional Google sign-in uses Firebase Authentication. After the account registration notice and consent, verified name and email, app version, platform, first and latest sign-in times are recorded for app administration. Sign-in does not grant access to Gmail or Drive contents; authentication tokens are not written to the administrative registry. Switching accounts does not automatically switch or restore a workspace.
- AppCore records an anonymous installation identifier, platform, version and last contact time for device and release management. With notification permission, Firebase Cloud Messaging uses a subscription token to deliver messages. You can disable notifications in the app or Android settings. The app reads update, maintenance and in-app announcement policies. The current HatchTracker scope excludes usage analytics, performance tracking and Crashlytics.
- You can delete your administrative account record in account settings; this does not delete work data or your Google account. Signing in again with consent may create a new record. Opting out requests removal of push subscriptions when connectivity is available. Manage exported files and backups with your chosen provider; uninstalling may remove local data, so keep an independent backup. For privacy inquiries or other administrative deletion requests, contact the app administrator through the support channel supplied with your app; do not post personal data publicly.
- Google, Firebase and your selected storage provider have their own privacy policies. Never share your Google password or app signing key.

Google privacy policy: https://policies.google.com/privacy
Firebase privacy information: https://firebase.google.com/support/privacy
