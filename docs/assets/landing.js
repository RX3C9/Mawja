// Mawja landing page: Arabic default with an English toggle, screenshots follow the language, subtle 3D tilt.
(function () {
  'use strict';
  var T = {
    ar: {
      'doc.title': 'موجة · اسمع وشوف على موجتك',
      brand: 'موجة',
      'nav.features': 'المميزات', 'nav.madd': 'مدّ', 'nav.screens': 'لقطات', 'nav.workshop': 'ورشة المخترع', 'nav.download': 'تحميل',
      'hero.eyebrow': 'أندرويد · مجاني ومفتوح المصدر', 'hero.t1': 'اسمع وشوف', 'hero.t2': 'على موجتك',
      'hero.lead': 'فيديو وموسيقى بهوية عربية فاخرة، من غير إعلانات ولا تتبّع. معاه «مدّ» المحمّل المستقل، وعقل على جهازك بمفتاحك انت.',
      'cta.download': 'حمّل موجة', 'cta.workshop': 'ورشة المخترع',
      'badge.ads': 'من غير إعلانات', 'badge.ar': 'عربي أولاً', 'badge.android': 'أندرويد ٨ أو أحدث',
      'f.h': 'مريحة لدرجة إنك متاخدش بالك منها', 'f.sub': 'كل حاجة في موجة معمولة عشان تختفي وتسيبك مع اللي بتتفرج عليه.',
      'f1.t': 'إيماءات المشغّل', 'f1.d': 'نقرتين ±١٠ ثواني بتتضاعف، ضغطة مطوّلة 2x، سحب الجنب للإضاءة والصوت، وسحب لتحت لمشغّل عائم.',
      'f2.t': 'زجاج النيل', 'f2.d': 'طبقات زجاج بعمق حقيقي، ثيمات ملكية (النيل، الذهب الفرعوني، الزمرد، منتصف الليل)، وخط عربي واحد متناسق.',
      'f3.t': 'سمفونية موجة', 'f3.d': 'أصوات واجهة قصيرة وهادية من عائلة موسيقية واحدة، واهتزاز متظبّط على كل صوت، ومحسّن صوت للكلام والموسيقى.',
      'f4.t': 'عقل موجة', 'f4.d': 'فصول وملخصات، «اسأل الفيديو»، فلتر «عندي ١٥ دقيقة»، ومزاجي. بمفتاح Gemini المجاني بتاعك أو على الجهاز، ومن غير ما بياناتك تطلع لسيرفر موجة.',
      'f5.t': 'وضع السرير والوقت', 'f5.d': 'بعد نص الليل الألوان تدفى، والمؤقت يوقّف في آخر المشهد مش في نص الجملة، وحارس الوقت بيقترح استراحة بهدوء.',
      'f6.t': 'خصوصيتك الأول', 'f6.d': 'من غير إعلانات ولا تتبّع، وتخطّي الإعلانات المدمجة تلقائياً، والسجل على جهازك. موجة مش تابعة ليوتيوب ولا لجوجل.',
      'f7.t': 'المدار', 'f7.d': 'كمّل من نفس الثانية على جهاز تاني، تحميل عابر للأجهزة، وحافظة موحدة، بربط آمن بكود أو QR.', soon: 'قريباً',
      'f8.t': 'موجة الملكي', 'f8.d': 'ثيمات وحزم أصوات كاملة، عقل موجة بلا حدود، وتيربو «مدّ». العضوية بتدفع لخدمات موجة نفسها، مش لمحتوى يوتيوب.',
      'm.eyebrow': 'تطبيق مستقل', 'm.t': '«مدّ» بيحمّل', 'm.t2': 'أي حاجة',
      'm.d': 'محمّل موجة المستقل: خيوط متعددة واستكمال بعد انقطاع النت، فيديو أو صوت بالجودة اللي تختارها، وطابور تحميل منظم. بيشتغل لوحده أو مع موجة.',
      'm.l1': 'استكمال تلقائي بعد ما النت يقطع', 'm.l2': 'فيديو أو صوت بس، بالجودة اللي تحبها', 'm.l3': 'مرتبط بموجة بتوقيع واحد ومن غير ما تطبيق غريب يكلّمه',
      's.h': 'لقطات حقيقية', 's.sub': 'متصوّرة تلقائياً من البناء على محاكي أندرويد.',
      's.home': 'الرئيسية', 's.subs': 'الاشتراكات', 's.lib': 'المكتبة', 's.themes': 'الثيمات', 's.settings': 'الإعدادات',
      'w.eyebrow': 'كل ٦ ساعات', 'w.t': 'ورشة المخترع', 'w.cta': 'افتح الورشة',
      'w.d': 'لوحة مفتوحة بتخترع لموجة ميزات مش موجودة في أي تطبيق فيديو أو تحميل، وتفحص كل فكرة قدام اللي موجود فعلاً، وتديها درجة. شوف الأفكار وصوّت عليها.',
      'd.h': 'حمّل موجة', 'd.sub': 'كل الإصدارات على GitHub، مجانية ومفتوحة المصدر.',
      'd.s1': 'افتح صفحة الإصدارات ونزّل ملف APK بتاع آخر إصدار.', 'd.s2': 'اسمح بالتثبيت من المتصفح أو مدير الملفات لما أندرويد يسألك.', 'd.s3': 'ثبّت موجة، ولو عايز تحمّل، ثبّت «مدّ» من نفس الصفحة.',
      'd.cta': 'صفحة الإصدارات على GitHub', 'foot.privacy': 'الخصوصية',
      'foot.credit': 'موجة برنامج حر تحت رخصة GPL-3.0، ومبني على مشروع Flow مفتوح المصدر من A-EDev والمساهمين فيه. موجة مش تابعة ليوتيوب ولا لجوجل.'
    },
    en: {
      'doc.title': 'Mawja · Ride your own wave',
      brand: 'Mawja',
      'nav.features': 'Features', 'nav.madd': 'Madd', 'nav.screens': 'Screens', 'nav.workshop': 'Inventor Workshop', 'nav.download': 'Download',
      'hero.eyebrow': 'Android · free and open source', 'hero.t1': 'Watch and listen', 'hero.t2': 'on your own wave',
      'hero.lead': 'Video and music with a refined Arabic-first identity, no ads and no tracking. With Madd, the independent downloader, and an on-device brain that runs on your own key.',
      'cta.download': 'Download Mawja', 'cta.workshop': 'Inventor Workshop',
      'badge.ads': 'No ads', 'badge.ar': 'Arabic-first', 'badge.android': 'Android 8.0+',
      'f.h': 'So smooth you stop noticing it', 'f.sub': 'Everything in Mawja is built to get out of the way and leave you with what you are watching.',
      'f1.t': 'Player gestures', 'f1.d': 'Double tap ±10 s that stacks, long press for 2x, side swipes for brightness and volume, swipe down for a floating player.',
      'f2.t': 'Nile Glass', 'f2.d': 'Layered glass with real depth, royal themes (Nile, Pharaoh Gold, Emerald, Midnight) and one consistent Arabic typeface.',
      'f3.t': 'Mawja Symphony', 'f3.d': 'Short, calm interface sounds from one musical family, matched haptics, and an enhancer for speech and music.',
      'f4.t': 'Mawja Brain', 'f4.d': 'Chapters and summaries, "ask the video", an "I have 15 minutes" filter and moods. On your free Gemini key or on-device, with nothing sent to a Mawja server.',
      'f5.t': 'Bedtime and time', 'f5.d': 'After midnight colours warm up, the sleep timer stops at the end of a scene rather than mid-sentence, and a time guardian gently suggests a break.',
      'f6.t': 'Privacy first', 'f6.d': 'No ads, no tracking, sponsor segments skipped automatically, history kept on your device. Mawja is not affiliated with YouTube or Google.',
      'f7.t': 'Orbit', 'f7.d': 'Continue from the same second on another device, download across devices and share one clipboard, paired securely with a code or QR.', soon: 'Coming soon',
      'f8.t': 'Mawja Royal', 'f8.d': 'Every theme and sound pack, Mawja Brain without limits and Madd Turbo. Memberships pay for Mawja\'s own services, never for YouTube content.',
      'm.eyebrow': 'Standalone app', 'm.t': 'Madd downloads', 'm.t2': 'anything',
      'm.d': 'Mawja\'s independent downloader: multi-threaded, resumes after the connection drops, video or audio at the quality you pick, and a tidy download queue. Works on its own or with Mawja.',
      'm.l1': 'Resumes by itself after the connection drops', 'm.l2': 'Video or audio only, at the quality you like', 'm.l3': 'Linked to Mawja by one signature, so no stranger app can talk to it',
      's.h': 'Real screens', 's.sub': 'Captured automatically by the build on an Android emulator.',
      's.home': 'Home', 's.subs': 'Subscriptions', 's.lib': 'Library', 's.themes': 'Themes', 's.settings': 'Settings',
      'w.eyebrow': 'Every 6 hours', 'w.t': 'Inventor Workshop', 'w.cta': 'Open the workshop',
      'w.d': 'An open board that invents features for Mawja that no video or download app has, checks each idea against what already exists, and scores it. See the ideas and vote on them.',
      'd.h': 'Download Mawja', 'd.sub': 'Every release is on GitHub, free and open source.',
      'd.s1': 'Open the releases page and download the latest APK.', 'd.s2': 'Allow installs from your browser or file manager when Android asks.', 'd.s3': 'Install Mawja, and for downloads install Madd from the same page.',
      'd.cta': 'Releases on GitHub', 'foot.privacy': 'Privacy',
      'foot.credit': 'Mawja is free software under GPL-3.0, built on the open-source Flow project by A-EDev and contributors. Mawja is not affiliated with YouTube or Google.'
    }
  };

  function swapShots(lang) {
    document.querySelectorAll('img[data-shot]').forEach(function (img) {
      var name = img.getAttribute('data-shot');
      img.src = 'screenshots/' + name + '-' + lang + '.png';
      var cap = img.parentElement.querySelector('figcaption');
      img.alt = cap ? cap.textContent : '';
    });
  }

  var lang = window.Nile.initLang(T);
  swapShots(lang);
  window.Nile.onLang(swapShots);
  window.Nile.initTilt(document, 5);
})();
