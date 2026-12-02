/* ==========================================================================
   Parlor Shared UI Redesign Comparison Demo — Self-Contained Controller
   Zero remote calls, zero inline scripts/styles, CSP script-src 'self' safe.
   Source reference: rev d9f78320ffdfa3f4b22342f975166b214dca9671
   ========================================================================== */
(function () {
  'use strict';

  // Verified capture paths from /mnt/data/parlor-full-app-screens-xhigh/final-package/manifest.json
  // Served at /parlor-screens/images/... alongside /parlor-screens/shared-demo/
  const CAPTURE_INDEX = {"host-lobby-card":{"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/shared/host-room-code-ar-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/shared/host-room-code-ar-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/shared/host-room-code-en-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/shared/host-room-code-en-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"host-permission":{"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/682A4F87-86F6-49F6-B09A-AADAD3E05CC5.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/25BD777F-0F7F-4DE0-8558-97949D06C522.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/3D6DDDFC-9D71-40A1-9F78-D03169427BA5.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/66E6BDB1-C210-4C43-B550-E7193428F7BC.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/069F0094-DCF2-4DA5-B152-DA84981E54D4.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/149A77B2-B2DE-4FCA-8E39-C27D4190C131.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/5A5B8496-5CBB-4CEC-BFFF-91B5367B4802.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true}},"join-permission":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/3C8575C4-2084-427F-ADE2-455483667E5F.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/AE10B44D-B5E4-4191-A5F2-B08D62EC5CB8.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/47BFEC44-9411-4274-99AE-58BAA07D0C6B.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/DDEF25C5-4389-4F93-B465-5743309D9D21.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/039E7106-79C2-404A-A9D2-BB1995FF81C3.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/02E82BDE-529D-4556-9325-BFBC58378DC9.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/799DB93C-9A45-435C-90DA-7624C79705DC.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true}},"keyboard-entry":{"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/0EF2396D-3AEB-429E-8560-69830C757404.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/2C181383-C5F2-4270-B326-C570F6B14B47.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/19856374-8C45-404C-936F-36A73C0F24ED.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/5511C29D-67E9-463E-B716-B6840EA1F261.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/1A143294-481A-4CCE-A6A2-E7C28C87B608.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/3BB4A76A-2327-41E0-BAAB-03B5294DEBF5.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true}},"library":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/09282C65-95F8-49D3-A4AE-5B19D9985F58.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/09FFCBE7-6DE1-4061-8835-E12B100D82BB.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-library.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/489747DF-2084-4E95-960E-7A3650AB6051.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/0D713A0A-25A8-4492-BCD6-78315E6ED300.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/09394B2E-FEC3-4054-B801-76FE061E7D17.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/0E00C6CE-CE3A-4AA9-8FCA-39781D271A60.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/06B03E03-E4A3-4E8E-B345-DE3A035E604B.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/shared/home-ar-dark-1.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/shared/home-ar-light-1.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/shared/home-en-dark-1.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/shared/home-en-light-1.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.egyptian-dominoes":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/1F2020C3-9D7B-4F0F-B6E4-A825CBB44962.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/AD560921-E053-4DEB-93E2-3CC4EAE84B50.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-egyptian-dominoes-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/4A111973-12A4-437C-ABB1-F8D23D08AC6A.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/1AE48A7F-5F90-4133-A52C-8FC293E6C3F8.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/1E1BEEF4-9650-493B-9838-6F215BCC03FD.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/042DF1B4-86D4-48FB-92FF-69545FAEB0DF.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/5030BCCB-6F9D-48E6-A193-ACC6E8722466.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-egyptian-dominoes-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-egyptian-dominoes-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-egyptian-dominoes-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-egyptian-dominoes-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.ghamza":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/0164A2ED-A0B3-4824-84FA-4BD2D8C58D98.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/34858DC7-59CF-48B6-8332-280DB60E9014.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-ghamza-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/11FE7DC9-27B8-4987-BE4A-8E4EBA155624.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/39BE21C6-89A4-4F46-BC72-9589159BE8A5.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/A7BC9AD8-8B55-4FC3-9042-A0341EC2D65C.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/599FED00-D4FE-49D7-B381-F9657A5491AC.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/8EAF7913-DA57-4A46-A3D7-EE1D19398E62.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-ghamza-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-ghamza-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-ghamza-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-ghamza-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.last-light":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/283D29E2-AD71-4513-84F2-3514AD452833.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/261B4E67-BD89-4B7E-97F7-4CCAADE75ABF.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-last-light-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/624D8198-700E-431A-B17F-018D38BE9D0F.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/BBAE3566-3EDC-4670-A68D-D5B18B8EC889.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/B5034625-BC90-4A74-9256-74FCAA026CD9.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/4EEF8DF5-1D4F-4621-9E17-1B39B232C126.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/B0D086EE-3DB6-435B-8318-D14B17855A81.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-last-light-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-last-light-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-last-light-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-last-light-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.mafia":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/E843E1AC-C5A0-43EF-8EE7-A265B7D29393.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/B0C88933-7AAC-49D2-B7E1-AB06D824EEBB.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-mafia-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/6DFB068F-EF11-4A2F-BCED-78D0E1591BFB.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/84D03E03-F5BA-419C-9BBD-B1E5C67CDA54.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/758BA900-126E-4479-9FE7-CA20F7CD65B8.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/31053C3D-077D-4C8B-8930-EB6AACE54B3A.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/548637CC-5A04-4176-BF71-EB8A82EA7E76.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-mafia-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-mafia-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-mafia-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-mafia-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.whodunit":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/B1C35AB1-83F6-43D5-BE0A-9BB6A711CBD2.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/39D3FBF2-0979-48A5-94CE-72EFE9F1F9A3.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-whodunit-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/B2CFFF45-82AA-4FE0-83A9-520FAD26A9EC.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/ACE571C4-FE31-4529-8F16-FC59ECC6ABD2.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/50A3D879-EBA3-49A9-8FBE-F18ED0E54E00.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/7ABC3808-3D71-49D7-8D92-6C4A77B1A448.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/D07835A3-9EF3-4022-A5DA-3BAD6A1B77FE.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-whodunit-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-whodunit-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-whodunit-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-whodunit-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"mode-picker.word-impostor":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/2E20B2C0-6C3A-41B2-A1AF-B2B35A37A984.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/52FE1F29-91B9-47E6-98EB-BE5FD19443E2.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|ar|dark":{"src":"/parlor-screens/images/android/standard-phone/android-standard-phone-ar-EG-dark-1.3x-1080x2280-word-impostor-mode-picker.png","platform":"Android Emulator","profile":"standard-phone","device":"Pixel 4","px":"1080x2280","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/34821CAF-E122-4814-A1E7-AD43B71DF972.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/7132801D-9BA9-4AF2-8944-60762159A04A.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/1B5479FB-BCB7-4C58-8136-0EF40FFD4E6B.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/5B95CD12-BF85-43B2-9703-6945ABC0CFA4.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/858C4672-CB53-4494-9C1D-C3A60D36619A.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/games/setup-word-impostor-ar-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/games/setup-word-impostor-ar-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/games/setup-word-impostor-en-dark-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/games/setup-word-impostor-en-light-2.0-320dp.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"name-entry":{"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/458F7938-6684-4FD4-A981-E20833005FB3.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/325C52EA-FECE-4CE7-AB94-97CD73752E5E.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/04272E9B-26C1-45DC-904A-7339547B1A2F.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/37944B38-2536-4976-9DDA-652E989E33CF.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/078DC582-33B2-4D1C-9694-3A463CEA80C1.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/0D10407F-7FEF-4189-8369-59FF2DE7C616.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/89B78E15-582D-40F1-AD14-EF00C19EE5A6.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true}},"recovery":{"desktop|en|light":{"src":"/parlor-screens/images/desktop/shared/recovery-en-light-1.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"390x740","isNative":false}},"room-code-entry":{"standard|ar|light":{"src":"/parlor-screens/images/ios/standard-phone/light/09F5F205-A543-49DC-9964-5492DE0AE7AB.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"standard|en|light":{"src":"/parlor-screens/images/ios/standard-phone/light/59C363E6-6323-43E7-86F0-48685AC7F900.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"small|en|light":{"src":"/parlor-screens/images/ios/small-phone/light/196DFCCB-C4B5-47CB-AC7F-A372389BAE97.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"small|ar|light":{"src":"/parlor-screens/images/ios/small-phone/light/2ACF7DF0-A112-49E9-93E5-CCCBC3DA7A9B.png","platform":"iOS Simulator","profile":"small-phone","device":"iPhone SE (3rd generation)","px":"750x1334","isNative":true},"standard|en|dark":{"src":"/parlor-screens/images/ios/standard-phone/dark/BF24B6EC-F275-4E64-8E56-D43EB51A8273.png","platform":"iOS Simulator","profile":"standard-phone","device":"iPhone 16","px":"1178x2556","isNative":true},"tablet|en|light":{"src":"/parlor-screens/images/ios/tablet/light/04FE4A55-6D1A-4B35-A14C-E686165B8DFD.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"tablet|ar|light":{"src":"/parlor-screens/images/ios/tablet/light/7A891C4D-C563-44B4-B394-ED1A87DE06B6.png","platform":"iOS Simulator","profile":"tablet","device":"iPad (10th generation)","px":"1640x2360","isNative":true},"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/shared/join-room-code-ar-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/shared/join-room-code-ar-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/shared/join-room-code-en-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/shared/join-room-code-en-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}},"settings":{"desktop|ar|dark":{"src":"/parlor-screens/images/desktop/shared/settings-appearance-ar-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|ar|light":{"src":"/parlor-screens/images/desktop/shared/settings-appearance-ar-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|dark":{"src":"/parlor-screens/images/desktop/shared/settings-appearance-en-dark-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false},"desktop|en|light":{"src":"/parlor-screens/images/desktop/shared/settings-appearance-en-light-2.0.png","platform":"Desktop","profile":"desktop-seeded","device":"Desktop seeded fixture","px":"320x740","isNative":false}}};

  // Exact ParlorArtwork miniature prints ported verbatim from ParlorArtwork.kt
  const ARTWORK_SVG = {
    'whodunit': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M.4,4.2 Q5.6,1 10.6,3.2 T22.6,2.7 V3 Q17,5.8 10.6,3.6 T.4,4.6 Z M.4,5.4 Q5.6,2.2 10.6,4.4 T22.6,3.9 V4.2 Q17,7 10.6,4.8 T.4,5.8 Z M13.6,20.7 H23.2 V21 H13.6 Z M16.4,21.8 H23.2 V22.1 H16.4 Z"/>
      <g transform="rotate(-13 12 12)">
        <path fill="#FFE7BD" d="M2,6 H22 V18 H2 Z"/>
        <path fill="#654765" d="M2,6 L12,12.4 L22,6 L12,13.5 Z M2,18 L8.8,11.8 L9.3,12.2 Z M22,18 L15,12.2 L15.5,12 Z M3.4,15.5 H6.8 V15.8 H3.4 Z M3.4,16.3 H5.8 V16.6 H3.4 Z M15.9,10.3 l1,.6 .3,1.1 -.3,1.1 -1,.6 -1.2,-.1 -.9,-.8 -.1,-1.2 .7,-1 Z"/>
        <path fill="#FFE7BD" d="M14.9,12 l.6,-.8 .6,.8 -.6,.8 Z"/>
      </g>
    </svg>`,
    'mafia': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M1,22 H12 V23 H1 Z M13,1 l.35,.9 .9,.35 -.9,.35 -.35,.9 -.35,-.9 -.9,-.35 .9,-.35 Z"/>
      <path fill="#FFE7BD" d="M21.8,1.2 l.2,.6 .6,.2 -.6,.2 -.2,.6 -.2,-.6 -.6,-.2 .6,-.2 Z M2,19 V7 Q2,3 6.3,3 Q10.6,3 10.6,7 V19 Z M13.4,21 V9 Q13.4,5 17.7,5 Q22,5 22,9 V21 Z"/>
      <path fill="#354769" d="M3,18 V7 Q3,4 6.3,4 Q9.6,4 9.6,7 V18 Z M17.4,5.8 H18 V20 H17.4 Z M14,11 H21.5 V11.6 H14 Z"/>
      <path fill="#FFE7BD" d="M6.9,5.2 Q4.8,8.3 8.6,8.6 Q6.3,10.4 5.4,8.5 Q4.4,6.3 6.9,5.2 Z M1,19.7 H11.6 V20.4 H1 Z M12.4,21.7 H23 V22.4 H12.4 Z"/>
      <path fill="#354769" d="M14,20 V16.5 L15.8,14.5 L17.2,16 V20 Z M18.5,20 V17.8 L20,16 L21.4,17.6 V20 Z"/>
    </svg>`,
    'last-light': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M1,14 L2.8,12 L2.3,14.6 Z M18,2.3 L19,0 L19,2 Z M21.6,5 L23.5,3.3 L22.7,5.8 Z M1,18 L2.2,16 L1.9,18.7 Z"/>
      <g transform="rotate(-19 10 12)">
        <path fill="#FFE7BD" d="M4,4 H15 V20 H4 Z"/>
        <path fill="#A95429" d="M4.7,4.7 H14.3 V19.3 H4.7 Z"/>
        <path fill="#FFE7BD" d="M5.5,7 L8,5.5 H9 L5.5,7.7 Z M5.5,9 L11,5.5 H12 L5.5,9.7 Z M5.5,11 L14,5.5 V6.2 L5.5,11.7 Z"/>
      </g>
      <g transform="rotate(10 14 12)">
        <path fill="#FFE7BD" d="M8,3 H20 V21 H8 Z"/>
        <path fill="#A95429" d="M14.7,6 C15.4,9 12.2,10.2 13.8,12.4 Q15.7,11.1 16,9.7 C19.4,15.4 15.7,17.7 14.1,17.7 C10.2,17.7 9.6,13.5 11.4,11.2 Q11.5,12.6 12,13 C11.5,9.4 14,9 14.7,6 Z M9,4 H12 V4.4 H9 Z M16,19.6 H19 V20 H16 Z"/>
      </g>
    </svg>`,
    'egyptian-dominoes': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M16,3 l.5,.1 -.5,3.1 -.5,-.1 Z M17.3,3.2 l.5,.1 -.5,3.1 -.5,-.1 Z M18.6,3.4 l.5,.1 -.5,3.1 -.5,-.1 Z M15,5.4 l5.1,-1 .1,.4 -5.1,1 Z M0,21 H6.2 V21.3 H0 Z M0,22 H4.3 V22.3 H0 Z"/>
      <g transform="rotate(-16 12 12)">
        <path fill="#FFE7BD" d="M1,12 H15 V19 H1 Z M15.4,5 H22.4 V19 H15.4 Z"/>
        <path fill="#40568B" d="M7.8,12.5 H8.2 V18.5 H7.8 Z M15.9,11.8 H21.9 V12.2 H15.9 Z"/>
        <circle fill="#40568B" cx="3" cy="14" r="0.65"/><circle fill="#40568B" cx="4.5" cy="15.5" r="0.65"/><circle fill="#40568B" cx="6" cy="17" r="0.65"/>
        <circle fill="#40568B" cx="9.7" cy="14" r="0.65"/><circle fill="#40568B" cx="11.5" cy="14" r="0.65"/><circle fill="#40568B" cx="13.3" cy="14" r="0.65"/>
        <circle fill="#40568B" cx="9.7" cy="17" r="0.65"/><circle fill="#40568B" cx="11.5" cy="17" r="0.65"/><circle fill="#40568B" cx="13.3" cy="17" r="0.65"/>
        <circle fill="#40568B" cx="17.4" cy="14" r="0.65"/><circle fill="#40568B" cx="17.4" cy="15.5" r="0.65"/><circle fill="#40568B" cx="17.4" cy="17" r="0.65"/>
        <circle fill="#40568B" cx="20.4" cy="14" r="0.65"/><circle fill="#40568B" cx="20.4" cy="15.5" r="0.65"/><circle fill="#40568B" cx="20.4" cy="17" r="0.65"/>
        <circle fill="#40568B" cx="18.9" cy="8.5" r="0.65"/>
      </g>
    </svg>`,
    'ghamza': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M.3,15 Q5,20 10,15.2 Q5.2,21 .3,15 Z M14,3 Q18,0 22,2 Q18,1.2 14,3 Z"/>
      <path fill="#FFE7BD" d="M.6,11.8 Q5.6,3 11.8,10.3 Q6.6,18 .6,11.8 Z M13,10.4 Q18.6,14.6 23.6,7.6 Q20.4,17 13,10.4 Z M2,7 Q6.1,2.4 9.8,4.6 Q5.4,4.1 2,7 Z M16,7.8 Q19,4.5 22.5,5.2 Q18.7,6.1 16,7.8 Z M12.9,16.4 l.7,1.8 1.8,.7 -1.8,.7 -.7,1.8 -.7,-1.8 -1.8,-.7 1.8,-.7 Z"/>
      <circle fill="#26736E" cx="6.9" cy="10.4" r="2.5"/>
    </svg>`,
    'word-impostor': `<svg viewBox="0 0 24 24" aria-hidden="true">
      <path fill="rgba(255,231,189,0.36)" d="M1,19 H5 V19.35 H1 Z M1,20 H4 V20.35 H1 Z M19,3 H23 V3.35 H19 Z M18,4 H23 V4.35 H18 Z"/>
      <g transform="rotate(-12 12 12)">
        <path fill="#FFE7BD" d="M2,4 H17 V13 H7 L3,16 V13 H2 Z"/>
        <path fill="#833D59" d="M4,6.4 H14.8 V7.1 H4 Z M4,8.6 H11 V9.3 H4 Z"/>
      </g>
      <g transform="rotate(9 15 15)">
        <path fill="#833D59" d="M6,10 H23 V20 H21.5 V23.8 L15.8,20 H6 Z"/>
        <path fill="#FFE7BD" d="M6.6,10.6 H22.4 V19.4 H20.9 V22.6 L16,19.4 H6.6 Z"/>
        <path fill="#833D59" d="M9,16.7 H20 V17.2 H9 Z M9,12 H10.3 L9.7,14 H8.7 Z M11.1,12 H12.4 L11.8,14 H10.8 Z"/>
      </g>
    </svg>`
  };

  // Proposed v3 original minimalist SVG game covers (local same-origin static assets)
  const PROPOSED_COVERS = {
    'whodunit': './assets/covers/whodunit.svg',
    'mafia': './assets/covers/mafia.svg',
    'last-light': './assets/covers/last-light.svg',
    'egyptian-dominoes': './assets/covers/egyptian-dominoes.svg',
    'ghamza': './assets/covers/ghamza.svg',
    'word-impostor': './assets/covers/word-impostor.svg'
  };

  function renderProposedCover(gameId, extraClass) {
    const src = PROPOSED_COVERS[gameId] || PROPOSED_COVERS['last-light'];
    return `<div class="pro-art-frame ${extraClass} pro-cover-bg-${gameId}">
      <img class="pro-cover-img" src="${src}" alt="" loading="eager" decoding="async">
    </div>`;
  }

  // Original minimalist geometric emblems for local Profile avatars (zero third-party assets)
  const AVATARS = [
    {
      id: 'lantern', tone: 'av-tone-amber', label: { en: 'Lantern', ar: 'فانوس' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 5h6"/><path d="M8 8h8l1 9a3 3 0 0 1-3 3h-4a3 3 0 0 1-3-3l1-9z"/><path d="M12 11.5c1.1 1.4 1.6 2.4 1.6 3.3a1.6 1.6 0 1 1-3.2 0c0-.9.5-1.9 1.6-3.3z" fill="currentColor" stroke="none"/></svg>`
    },
    {
      id: 'crescent', tone: 'av-tone-slate', label: { en: 'Moon', ar: 'هلال' },
      svg: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M15.6 4.4A8 8 0 1 0 19.6 16a6.4 6.4 0 1 1-4-11.6z"/></svg>`
    },
    {
      id: 'magnifier', tone: 'av-tone-plum', label: { en: 'Clue', ar: 'عدسة' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="6"/><path d="m20 20-4.2-4.2"/></svg>`
    },
    {
      id: 'wink', tone: 'av-tone-pine', label: { en: 'Wink', ar: 'غمزة' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><circle cx="8" cy="12" r="2.2" fill="currentColor" stroke="none"/><path d="M14 12.5c1.3 1.7 3.7 1.7 5 0"/><path d="M4.5 12c1.6-2.3 5.4-2.3 7 0-1.6 2.3-5.4 2.3-7 0z"/></svg>`
    },
    {
      id: 'domino', tone: 'av-tone-cobalt', label: { en: 'Tile', ar: 'دومنة' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" aria-hidden="true"><rect x="7" y="3" width="10" height="18" rx="2.5"/><line x1="8" y1="12" x2="16" y2="12"/><circle cx="12" cy="7.5" r="1.2" fill="currentColor" stroke="none"/><circle cx="10.2" cy="15.5" r="1.1" fill="currentColor" stroke="none"/><circle cx="13.8" cy="17.8" r="1.1" fill="currentColor" stroke="none"/></svg>`
    },
    {
      id: 'spark', tone: 'av-tone-bronze', label: { en: 'Star', ar: 'نجمة' },
      svg: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M12 3c.9 4.7 2.3 6.1 7 7-4.7.9-6.1 2.3-7 7-.9-4.7-2.3-6.1-7-7 4.7-.9 6.1-2.3 7-7z"/></svg>`
    },
    {
      id: 'speech', tone: 'av-tone-wine', label: { en: 'Bluff', ar: 'حوار' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linejoin="round" aria-hidden="true"><path d="M5 6h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2h-7l-4 3v-3H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z"/><circle cx="9" cy="11.5" r="1" fill="currentColor" stroke="none"/><circle cx="12" cy="11.5" r="1" fill="currentColor" stroke="none"/><circle cx="15" cy="11.5" r="1" fill="currentColor" stroke="none"/></svg>`
    },
    {
      id: 'shield', tone: 'av-tone-obsidian', label: { en: 'Table', ar: 'طاولة' },
      svg: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 19v-7a6 6 0 0 1 12 0v7"/><path d="M12 8.2c.4 2.1 1.1 2.8 3.2 3.2-2.1.4-2.8 1.1-3.2 3.2-.4-2.1-1.1-2.8-3.2-3.2 2.1-.4 2.8-1.1 3.2-3.2z" fill="currentColor" stroke="none"/></svg>`
    }
  ];

  function getAvatarById(id) {
    return AVATARS.find((a) => a.id === id) || AVATARS[0];
  }

  function renderAvatarEmblem(avatarId, sizeCls) {
    const av = getAvatarById(avatarId);
    return `<span class="pro-emblem-avatar ${av.tone} ${sizeCls || 'av-sz-sm'}" aria-hidden="true">${av.svg}</span>`;
  }

  // Authentic ParlorMark flame icon (Current) + clean Proposed UI glyphs
  const ICONS = {
    flame: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M13.7,1 C15.4,7.2 9.4,9.4 10.6,14.4 C11.3,17.5 13.9,18.5 15.1,17.8 C13.9,13.9 16.3,11.3 17.5,9.6 C21.8,15.4 17.5,22.1 12.7,23 C4.8,23.5 1.7,17.3 4.6,11.5 C6.5,7.9 10.8,5.5 13.7,1 Z"/></svg>`,
    parlorMark: `<svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M5.25 19.25V11a6.75 6.75 0 0 1 13.5 0v8.25" fill="currentColor" fill-opacity="0.18" stroke="currentColor" stroke-width="2.15" stroke-linecap="round"/><path d="M12 7.2C12.48 9.95 13.4 10.88 16.15 11.35C13.4 11.82 12.48 12.75 12 15.5C11.52 12.75 10.6 11.82 7.85 11.35C10.6 10.88 11.52 9.95 12 7.2Z" fill="currentColor"/></svg>`,
    back: `<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="flip-rtl" aria-hidden="true"><path d="M19 12H5"/><path d="M12 19l-7-7 7-7"/></svg>`,
    chevron: `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" class="flip-rtl" aria-hidden="true"><path d="M9 18l6-6-6-6"/></svg>`,
    chevronPrev: `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" class="flip-rtl" aria-hidden="true"><path d="M15 18l-6-6 6-6"/></svg>`,
    arrowUpRight: `<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" class="flip-rtl" aria-hidden="true"><path d="M7 17L17 7"/><path d="M8 7h9v9"/></svg>`,
    play: `<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M7 5.5v13l11-6.5-11-6.5z"/></svg>`,
    games: `<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="5" width="7" height="6" rx="1.5"/><rect x="14" y="5" width="7" height="6" rx="1.5"/><rect x="3" y="14" width="7" height="5" rx="1.5"/><rect x="14" y="14" width="7" height="5" rx="1.5"/></svg>`,
    profile: `<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8.5" r="3.5"/><path d="M5 19.5c1.5-3.4 4.1-5 7-5s5.5 1.6 7 5"/></svg>`,
    settings: `<svg viewBox="0 0 24 24" width="20" height="20" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.85 1 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>`,
    pass: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="8" y="3" width="10" height="18" rx="2"/><circle cx="4.5" cy="10" r="1.8" fill="currentColor" stroke="none"/><circle cx="4" cy="15.5" r="1.4" fill="currentColor" stroke="none"/></svg>`,
    host: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="18" r="1.6" fill="currentColor" stroke="none"/><path d="M8.5 14.5a5 5 0 0 1 7 0"/><path d="M5 11a10 10 0 0 1 14 0"/></svg>`,
    join: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="5" width="11" height="14" rx="2"/><rect x="15.5" y="7.5" width="6" height="10" rx="1.4"/></svg>`,
    keypad: `<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true"><rect x="4" y="4" width="4" height="4" rx="1"/><rect x="10" y="4" width="4" height="4" rx="1"/><rect x="16" y="4" width="4" height="4" rx="1"/><rect x="4" y="10" width="4" height="4" rx="1"/><rect x="10" y="10" width="4" height="4" rx="1"/><rect x="16" y="10" width="4" height="4" rx="1"/><rect x="10" y="16" width="4" height="4" rx="1"/></svg>`,
    edit: `<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4 12.5-12.5z"/></svg>`,
    clockTable: `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M5.5 19V11a6.5 6.5 0 0 1 13 0v8"/><circle cx="12" cy="11.5" r="3"/><path d="M12 10v1.8l1.2.9"/></svg>`,
    shield: `<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/><path d="M9 12l2 2 4-4"/></svg>`,
    trash: `<svg viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6"/><path d="M14 11v6"/></svg>`,
    wifi: `<svg viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" aria-hidden="true"><path d="M5 12.55a11 11 0 0 1 14.08 0"/><path d="M8.53 16.11a6 6 0 0 1 6.95 0"/><circle cx="12" cy="20" r="1" fill="currentColor" stroke="none"/></svg>`,
    lock: `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>`
  };

  // Authentic 6-game catalog directly matching AppModule.kt + *GameShellBinding.kt
  const GAMES = [
    {
      id: 'whodunit',
      minPlayers: 6, maxPlayers: 6,
      supportsLocal: true, supportsLan: true,
      genre: { en: 'Deduction', ar: 'استنتاج' },
      title: { en: 'Whodunit', ar: 'من القاتل' },
      tagline: {
        en: 'Trade secrets, reveal evidence, and accuse carefully.',
        ar: 'تبادلوا الأسرار واكشفوا الأدلة واتهموا بحذر.'
      },
      preset: {
        en: ['Mansion Affair (6p)', 'Midnight Express (6p)'],
        ar: ['قضية القصر (٦ لاعبين)', 'قطار منتصف الليل (٦ لاعبين)']
      }
    },
    {
      id: 'mafia',
      minPlayers: 5, maxPlayers: 16,
      supportsLocal: true, supportsLan: true,
      genre: { en: 'Hidden roles', ar: 'أدوار خفية' },
      title: { en: 'Mafia', ar: 'حرامية وظباط' },
      tagline: {
        en: 'Hidden roles. Quiet choices. A town deciding whom to trust.',
        ar: 'أدوار خفية واختيارات صامتة وبلدة تقرر بمن تثق.'
      },
      preset: {
        en: ['Classic Town', 'Detective + Doctor'],
        ar: ['البلدة الكلاسيكية', 'محقق + طبيب']
      }
    },
    {
      id: 'last-light',
      minPlayers: 2, maxPlayers: 6,
      supportsLocal: true, supportsLan: true,
      genre: { en: 'Bluffing', ar: 'خداع' },
      title: { en: 'Last Light', ar: 'الضوء الأخير' },
      tagline: {
        en: 'Make your claim. Call their bluff. Keep your light.',
        ar: 'قدّم ادعاءك. اكشف خداعهم. حافظ على ضوئك.'
      },
      preset: {
        en: ['Standard Table', 'Quick Fuse'],
        ar: ['طاولة عادية', 'جولة سريعة']
      }
    },
    {
      id: 'egyptian-dominoes',
      minPlayers: 2, maxPlayers: 4,
      supportsLocal: false, supportsLan: true,
      genre: { en: 'Classic tiles', ar: 'دومنة كلاسيكية' },
      title: { en: 'Egyptian Dominoes', ar: 'الدومنة المصرية' },
      tagline: {
        en: 'Match the pips at either end. Empty your hand.',
        ar: 'طابِق النقط على أي طرف وخلّص قطعك.'
      },
      preset: {
        en: ['Individual (2–4p)', 'Teams 2v2 (4p)'],
        ar: ['فردي (٢–٤)', 'فِرَق ٢ ضد ٢ (٤)']
      }
    },
    {
      id: 'ghamza',
      minPlayers: 3, maxPlayers: 12,
      supportsLocal: false, supportsLan: true,
      genre: { en: 'Table watch', ar: 'ملاحظة' },
      title: { en: 'Ghamza', ar: 'غمزة' },
      tagline: {
        en: 'Watch the table. Who’s winking at the guests?',
        ar: 'راقب العيون. مين بيغمز للضيوف؟'
      },
      preset: {
        en: ['Classic Circle', 'Fast Rounds'],
        ar: ['دايرة كلاسيكية', 'جولات سريعة']
      }
    },
    {
      id: 'word-impostor',
      minPlayers: 3, maxPlayers: 12,
      supportsLocal: false, supportsLan: true,
      genre: { en: 'Word bluff', ar: 'لعبة كلمات' },
      title: { en: 'Word Impostor', ar: 'الإمبوستر' },
      tagline: {
        en: 'Ask questions. Find who’s bluffing about the word.',
        ar: 'اسألوا بعض واكتشفوا مين مش عارف الكلمة.'
      },
      preset: {
        en: ['Everyday Places', 'Egyptian Food'],
        ar: ['أماكن يومية', 'أكلات مصرية']
      }
    }
  ];

  // Authentic English & Arabic copy + v3 Obsidian Amber & Proposed Profile copy
  const STR = {
    en: {
      appName: 'Parlor',
      gamesTab: 'Games',
      profileTab: 'Profile',
      settingsTab: 'Settings',
      libraryTitle: 'Game library',
      helloPrefix: 'Hello,',
      guestName: 'Guest',
      homeSubtitle: 'Local Wi-Fi · Party Play',
      featuredTop: 'Featured',
      featuredAccent: 'Games',
      catalogTop: 'Parlor',
      catalogAccent: 'Game Library',
      playGameCta: (g) => `Play ${g}`,
      quickJoinKicker: 'Same Wi-Fi · 6-character code',
      quickJoinTitle: 'Join a Nearby Table',
      quickJoinSub: 'Jump straight into entering your host’s room code.',
      quickJoinAria: 'Quick join with a room code',
      openProfileAria: 'Open local profile',
      prevGameAria: 'Previous featured game',
      nextGameAria: 'Next featured game',
      gamesCount: (n) => n === 1 ? '1 game' : `${n} games`,
      filterAll: 'All',
      filterLocal: 'One phone',
      filterNearby: 'Nearby',
      localAndLan: 'One phone or nearby',
      nearbyOnly: 'Nearby phones',
      pillBoth: '1 phone · Wi-Fi',
      pillLan: 'Wi-Fi only',
      playersExact: (n) => `${n} players`,
      playersRange: (a, b) => `${a}–${b} players`,
      continueEyebrow: 'CONTINUE',
      savedOnDevice: 'Saved on this device',
      resumeGame: (g) => `Resume ${g}`,
      onThisPhone: 'On this phone',
      rejoinMp: 'Rejoin multiplayer game',
      rejoinSub: 'Return to your previous room.',
      remove: 'Remove',
      emptyTitle: 'No games for this setup',
      emptyBody: 'Choose All games to see another way to play.',
      showAllGames: 'Show all games',
      recoveryChecking: 'Checking saved games and resumable sessions…',
      recoveryUnavailTitle: 'Some recovery information is unavailable.',
      recoveryUnavailBody: 'Available games are listed below. Check again for missing saves.',
      checkAgain: 'Check again',
      setupEyebrow: 'GAME SETUP',
      onePhone: 'One phone',
      nearbyPhones: 'Nearby phones',
      passAndPlay: 'Pass and Play',
      passAndPlayBody: 'Pass the phone between turns.',
      soloUnavailable: 'Solo is not available.',
      lanNote: 'Connect everyone’s phone to the same Wi-Fi.',
      nearbyFlowHint: 'Same Wi-Fi → Saved seat or name → 6-character code & host approval',
      hostTitle: 'Host a room',
      hostBody: 'Create the code and lead the game.',
      joinTitle: 'Join with a code',
      joinBody: 'Enter the host’s six-character code.',
      permEyebrow: 'LOCAL NETWORK',
      permDeniedEyebrow: 'CHECK LOCAL NETWORK',
      permBlockedEyebrow: 'LOCAL NETWORK BLOCKED',
      permTitle: 'Let Parlor find the room',
      permBody: 'Parlor uses your local Wi-Fi network and Bonjour to host or find Party Play rooms. On iPhone, the system may ask for Local Network access when the next network step begins. Parlor does not use your location.',
      permDeniedBody: 'Parlor could not use the local network, but iOS did not say whether access was denied or the network was unavailable. Check Wi-Fi and Parlor’s Local Network setting, then retry.',
      permBlockedBody: 'Local Network access is blocked. Open Parlor’s app settings, enable Local Network, then return and retry.',
      noLocationBadge: 'No location data used · LAN only',
      openAppSettings: 'Open app settings',
      continueBtn: 'Continue',
      backBtn: 'Back',
      stepOf: (a, b) => `Step ${a} of ${b}`,
      nameTitleHost: 'What should the table call you?',
      nameTitlePeer: 'What should the host see?',
      nameHelp: 'Your name is the label shown for your seat in this room. It does not create an account, and you can change it next session.',
      nameHelpPro: 'Your display name is only a cosmetic seat label. It never controls room authorization, host approval, or session recovery.',
      nameField: 'Your name',
      namePlaceholder: 'e.g. Layla',
      seatPreviewLabel: 'Seat label in room',
      prefilledFromProfile: 'Prefilled from local Profile',
      saveToProfileTitle: 'Save to local Profile',
      saveToProfileSub: 'Auto-fill and skip duplicate name entry next time on this device.',
      updateProfileTitle: 'Update saved local Profile',
      updateProfileSub: 'Off = use this name for this room only.',
      continueToTable: 'Continue to Table',
      continueToCode: 'Continue to Code',
      savedSeatKicker: 'Saved local profile · skips name entry',
      activeSeatKicker: 'Playing as (prefilled)',
      changeNameBtn: 'Change name',
      editProfileBtn: 'Edit',
      joinCodeHelp: 'Get the six characters from the host.',
      joinCodeApproval: 'Wait for the host to approve your request.',
      joinCodeField: 'Room code',
      codeAlphabetHint: '6 letters & numbers · excludes 0, 1, I, O',
      findRoom: 'Find the room',
      codeNeededHint: (n) => `Enter 6-character code (${n}/6)`,
      roomIncompatible: 'This room belongs to another game or app version.',
      openingTable: 'Opening your table…',
      connectingRoom: 'Connecting to the room…',
      waitHostTitle: 'You are in. Waiting for the host to start.',
      hostedBy: (h) => `Hosted by ${h}`,
      waitStep1: 'Connected on local Wi-Fi',
      waitStep2: 'Host approved your seat',
      waitStep3: 'Waiting for host to start the table',
      findingStep1: 'Scanning local Wi-Fi for room',
      findingStep2: 'Waiting for host approval',
      findingStep3: 'Join lobby when admitted',
      roomErrorTitle: 'Could not continue',
      roomErrorBody: 'Check that everyone has the same app version and is on the same Wi-Fi. Retry the connection; no game action will be replayed.',
      tryAgain: 'Try again',
      openNewRoom: 'Open a new room',
      leaveBtn: 'Leave',
      lobbyWelcome: 'Your room is open',
      lobbyWelcomeBody: 'Share the code with your friends. Approve their requests, then start when everyone is here.',
      roomCodeLabel: 'ROOM CODE',
      sameWifiLabel: 'Same Wi-Fi · private devices',
      copyCode: 'Copy code',
      copiedToast: 'Room code copied',
      joinRequestsHeading: 'Join requests',
      wantsToJoin: (n) => `${n} wants to join`,
      approve: (n) => `Approve ${n}`,
      decline: (n) => `Decline ${n}`,
      approveShort: 'Approve',
      declineShort: 'Decline',
      playersCount: (n) => `Players · ${n}`,
      hostYou: 'Host · you',
      connected: 'Connected',
      waitingPlayers: 'Waiting for players. Share the room code.',
      makeItYourGame: 'Make it your game',
      startWith: (n) => n === 1 ? 'Start with 1 player' : `Start with ${n} players`,
      waitForAdmission: 'Approve or decline each join request before starting.',
      waitForPlayers: (range) => `Players needed to start: ${range}.`,
      readyToStart: 'Table ready · private hands stay on each device',
      settingsTitle: 'Settings',
      settingsSubtitle: 'Changes apply immediately and stay on this device.',
      languageLabel: 'Language',
      languageHelp: 'Choose the language for every game and screen.',
      langSystem: 'System',
      langSystemFull: 'System language',
      appearanceLabel: 'Appearance',
      appearanceHelp: 'Follow your device, or choose your favourite look.',
      appSystem: 'System',
      appLight: 'Light',
      appDark: 'Dark',
      a11yLabel: 'Accessibility',
      a11yHelp: 'Make play more comfortable for you.',
      reducedMotionTitle: 'Reduced motion',
      reducedMotionDesc: 'Less movement. Your device’s own reduced-motion setting always applies.',
      settingsSaveFailed: 'That setting could not be saved. Your previous choice is still active.',
      resumeFailEyebrow: 'RECOVERY UNAVAILABLE',
      resumeFailTitle: 'We couldn’t open this saved game.',
      resumeFailBody: 'The save is missing, damaged, or belongs to an incompatible app version. You can try again, permanently discard only this save, or return to your games.',
      resumeFailDiscard: 'Discard saved game',
      backToGames: 'Back to games',
      deleteTitle: 'Remove saved session?',
      deleteLocalBody: 'This deletes this saved game from this device. Other saved games and settings are not affected. This cannot be undone.',
      deleteMpBody: 'This removes your saved return access on this device. It does not end the room for other players. You may not be able to reclaim your seat. This cannot be undone.',
      keepSession: 'Keep session',
      reconnectingTitle: 'Reconnecting safely',
      reconnectingBody: 'Your seat is reserved for up to two minutes. Stay on the same Wi-Fi. Private screens are covered until the table is synchronized.',
      privateCoverBadge: 'Your private screen is covered',
      tableEndedTitle: 'This table has ended',
      tableEndedBody: 'A required player or the host left. No new points were awarded and no unfinished secrets were revealed.',
      exitHostTitle: 'End the room?',
      exitHostBody: 'Leaving as host ends this room for everyone. This multiplayer session cannot be resumed.',
      exitHostConfirm: 'End room and leave',
      exitPeerTitle: 'Leave this room?',
      exitPeerBody: 'Your membership and rejoin credential will be permanently deleted. You cannot rejoin this session after leaving.',
      exitPeerConfirm: 'Leave room',
      stayInGame: 'Stay in game',
      passAndPlayModalTitle: 'Pass & Play handoff',
      passAndPlayModalBody: 'From here, Parlor enters the game-specific Pass & Play setup. This demo focuses strictly on the Shared shell before gameplay starts.',
      gotIt: 'Back to Mode Picker',
      // Proposed Profile strings
      profileBadge: 'Proposed only',
      profileSubtitleGuest: 'Guest mode · No local profile saved yet',
      profileSubtitleSaved: 'Saved on this browser · Cosmetic seat identity',
      profilePlaytimeTitle: 'Total Active Playtime',
      profilePlaytimeSub: 'Completed games only · local browser storage',
      profileCompleted: 'Completed',
      profileWinsLosses: 'Wins / Losses',
      profileTiesUnscored: 'Ties / Unscored',
      profileCreateTitle: 'Create your local profile',
      profileEditTitle: 'Edit local profile',
      profileAvatarLabel: 'Choose a simple emblem',
      profileSaveBtn: 'Save local profile',
      profileGuestBtn: 'Continue as guest',
      profileCancelBtn: 'Cancel',
      profilePrivacyNote: 'Stored locally in browser storage. Display name is cosmetic only — never bound to machine authorization, room approval, or session recovery.',
      profileEmptyTitle: 'No completed games recorded yet',
      profileEmptyBody: 'Active playtime, outcomes, and per-game breakdown start honestly at zero. Parlor never fabricates stats, global ranks, or rewards.',
      profileBreakdownTitle: 'Per-Game Breakdown',
      profileBreakdownEmpty: 'Play breakdown appears once completed matches are recorded.',
      profileHistoryTitle: 'Recent Game History',
      profileHistoryEmpty: 'No recent rounds recorded yet.',
      profileFixtureKicker: 'Demo Fixture · Illustrative Only',
      profileFixtureTitle: 'Record illustrative completed result',
      profileFixtureNote: 'Browser approval fixture only — does not claim real native match telemetry. Disconnects or screen exits are never counted as losses.',
      fixtureWin: '+ Win (LAN)',
      fixtureLoss: '+ Loss (LAN)',
      fixtureTie: '+ Tie (LAN)',
      fixtureUnscored: '+ Unscored (Pass & Play)',
      outcomeWin: 'Win',
      outcomeLoss: 'Loss',
      outcomeTie: 'Tie',
      outcomeUnscored: 'Unscored',
      modeLanTag: 'LAN',
      modePassTag: 'Pass & Play',
      demoFixtureTag: 'Demo fixture',
      resetProfileBtn: 'Reset local profile & stats',
      resetProfileTitle: 'Reset local profile & stats?',
      resetProfileBody: 'This permanently clears your saved display name, chosen avatar, active playtime, and illustrative match history from this browser’s local storage.',
      resetProfileConfirm: 'Reset local data',
      curNotPresentEyebrow: 'PROPOSED-ONLY ADDITION',
      curNotPresentTitle: 'No Profile screen in Current Parlor',
      curNotPresentBody: 'Current production Parlor has only two bottom tabs (Games and Settings) and asks players to re-type a session-only name on every Host or Join flow.',
      curNotPresentB1: 'No saved display name or avatar on device',
      curNotPresentB2: 'No automatic Host/Join name prefill',
      curNotPresentB3: 'No local active playtime, breakdown, or match history',
      curJumpName: 'Compare with Current Player Name (Step 4)',
      curJumpSettings: 'Compare with Current Settings (Step 9)'
    },
    ar: {
      appName: 'بارلور',
      gamesTab: 'الألعاب',
      profileTab: 'ملفي',
      settingsTab: 'الإعدادات',
      libraryTitle: 'مكتبة الألعاب',
      helloPrefix: 'أهلاً،',
      guestName: 'ضيف',
      homeSubtitle: 'واي فاي محلي · لعب جماعي',
      featuredTop: 'ألعاب',
      featuredAccent: 'مختارة',
      catalogTop: 'مكتبة',
      catalogAccent: 'ألعاب بارلور',
      playGameCta: (g) => `العب ${g}`,
      quickJoinKicker: 'نفس الواي فاي · رمز من ٦ خانات',
      quickJoinTitle: 'انضم لطاولة قريبة',
      quickJoinSub: 'انتقل مباشرة لإدخال رمز الغرفة من المضيف.',
      quickJoinAria: 'انضمام سريع برمز غرفة',
      openProfileAria: 'فتح الملف المحلي',
      prevGameAria: 'اللعبة المختارة السابقة',
      nextGameAria: 'اللعبة المختارة التالية',
      gamesCount: (n) => n === 1 ? 'لعبة واحدة' : n === 2 ? 'لعبتان' : `${n} ألعاب`,
      filterAll: 'الكل',
      filterLocal: 'هاتف واحد',
      filterNearby: 'بالقرب منك',
      localAndLan: 'هاتف واحد أو هواتف قريبة',
      nearbyOnly: 'هواتف قريبة',
      pillBoth: 'هاتف · واي فاي',
      pillLan: 'واي فاي فقط',
      playersExact: (n) => `${n} لاعبين`,
      playersRange: (a, b) => `من ${a} إلى ${b} لاعبين`,
      continueEyebrow: 'متابعة',
      savedOnDevice: 'محفوظة على هذا الجهاز',
      resumeGame: (g) => `استئناف ${g}`,
      onThisPhone: 'على هذا الهاتف',
      rejoinMp: 'العودة إلى لعبة جماعية',
      rejoinSub: 'عُد إلى غرفتك السابقة.',
      remove: 'حذف',
      emptyTitle: 'لا توجد ألعاب بهذا الإعداد',
      emptyBody: 'اختر كل الألعاب لتجد طريقة أخرى للعب.',
      showAllGames: 'عرض كل الألعاب',
      recoveryChecking: 'جارٍ فحص الألعاب المحفوظة والجلسات القابلة للاستئناف…',
      recoveryUnavailTitle: 'بعض بيانات الاسترداد غير متاحة.',
      recoveryUnavailBody: 'الألعاب المتاحة معروضة بالأسفل. تحقّق مجددًا من الحفظ المفقود.',
      checkAgain: 'تحقّق مجددًا',
      setupEyebrow: 'إعداد اللعبة',
      onePhone: 'هاتف واحد',
      nearbyPhones: 'هواتف قريبة',
      passAndPlay: 'تمرير ولعب',
      passAndPlayBody: 'مرّروا الهاتف بين الأدوار.',
      soloUnavailable: 'اللعب المنفرد غير متاح.',
      lanNote: 'وصّل هواتف الجميع على نفس شبكة الواي فاي.',
      nearbyFlowHint: 'نفس الواي فاي ← الاسم المحفوظ ← كود ٦ خانات وموافقة المضيف',
      hostTitle: 'استضافة غرفة',
      hostBody: 'أنشئ الرمز وأدِر الطاولة.',
      joinTitle: 'الانضمام برمز',
      joinBody: 'أدخل رمز المضيف المكوّن من ٦ خانات.',
      permEyebrow: 'الشبكة المحلية',
      permDeniedEyebrow: 'تحقّق من الشبكة المحلية',
      permBlockedEyebrow: 'الشبكة المحلية محجوبة',
      permTitle: 'دع بارلور يعثر على الغرفة',
      permBody: 'يستخدم بارلور شبكة Wi-Fi المحلية وBonjour لاستضافة غرف اللعب الجماعي أو العثور عليها. على iPhone قد يطلب النظام إذن الشبكة المحلية عند بدء خطوة الشبكة التالية. لا يستخدم بارلور موقعك.',
      permDeniedBody: 'تعذّر على بارلور استخدام الشبكة المحلية، لكن iOS لم يحدد إن كان الوصول مرفوضًا أم الشبكة غير متاحة. تحقّق من Wi-Fi وإعداد الشبكة المحلية ثم أعد المحاولة.',
      permBlockedBody: 'الوصول إلى الشبكة المحلية محجوب. افتح إعدادات التطبيق وفعّل الشبكة المحلية، ثم عُد وأعد المحاولة.',
      noLocationBadge: 'لا يستخدم موقعك · شبكة محلية فقط',
      openAppSettings: 'فتح إعدادات التطبيق',
      continueBtn: 'متابعة',
      backBtn: 'رجوع',
      stepOf: (a, b) => `الخطوة ${a} من ${b}`,
      nameTitleHost: 'ماذا ستناديك المائدة؟',
      nameTitlePeer: 'ماذا سيرى المضيف؟',
      nameHelp: 'اسمك هو التسمية الظاهرة لمقعدك في هذه الغرفة. لا ينشئ حسابًا، ويمكنك تغييره في الجلسة القادمة.',
      nameHelpPro: 'اسم العرض للتسمية على الطاولة فقط ولا يُستخدم أبدًا في تصريح الجهاز أو موافقة المضيف أو استرداد الجلسة.',
      nameField: 'اسمك',
      namePlaceholder: 'مثلًا: ليلى',
      seatPreviewLabel: 'اسم مقعدك في الغرفة',
      prefilledFromProfile: 'تمت التعبئة تلقائيًا من ملفك المحلي',
      saveToProfileTitle: 'حفظ في ملفك المحلي',
      saveToProfileSub: 'تعبئة تلقائية وتخطي تكرار إدخال الاسم لاحقًا على هذا الجهاز.',
      updateProfileTitle: 'تحديث ملفك المحلي المحفوظ',
      updateProfileSub: 'إيقاف = استخدام هذا الاسم لهذه الغرفة فقط.',
      continueToTable: 'المتابعة إلى الطاولة',
      continueToCode: 'المتابعة إلى الرمز',
      savedSeatKicker: 'ملف محلي محفوظ · يتخطى إعادة إدخال الاسم',
      activeSeatKicker: 'تلعب باسم (تعبئة تلقائية)',
      changeNameBtn: 'تغيير الاسم',
      editProfileBtn: 'تعديل',
      joinCodeHelp: 'خذ الرمز من المضيف (٦ خانات).',
      joinCodeApproval: 'انتظر موافقة المضيف.',
      joinCodeField: 'رمز الغرفة',
      codeAlphabetHint: '٦ حروف وأرقام لاتينية · بدون 0 و1 وI وO',
      findRoom: 'العثور على الغرفة',
      codeNeededHint: (n) => `أدخل رمز الغرفة (${n}/6)`,
      roomIncompatible: 'الأوضة دي للعبة تانية أو نسخة تطبيق مختلفة.',
      openingTable: 'بنفتح الترابيزة…',
      connectingRoom: 'بنتصل بالأوضة…',
      waitHostTitle: 'إنت دخلت. مستنيين المضيف يبدأ.',
      hostedBy: (h) => `المضيف ${h}`,
      waitStep1: 'تم الاتصال على نفس الواي فاي',
      waitStep2: 'المضيف وافق على مقعدك',
      waitStep3: 'مستنيين المضيف يبدأ اللعبة',
      findingStep1: 'جارٍ البحث عن الغرفة على الواي فاي',
      findingStep2: 'في انتظار موافقة المضيف',
      findingStep3: 'الدخول للطاولة عند القبول',
      roomErrorTitle: 'مش قادرين نكمّل',
      roomErrorBody: 'اتأكدوا إن عندكم نفس نسخة التطبيق وعلى نفس الواي فاي. جرّب الاتصال تاني؛ مفيش خطوة هتتكرر تلقائيًا.',
      tryAgain: 'جرّب تاني',
      openNewRoom: 'افتح أوضة جديدة',
      leaveBtn: 'خروج',
      lobbyWelcome: 'غرفتك مفتوحة',
      lobbyWelcomeBody: 'شارك الرمز مع أصدقائك. وافق على طلباتهم ثم ابدأ عندما يكتمل الجميع.',
      roomCodeLabel: 'كود الأوضة',
      sameWifiLabel: 'نفس الواي فاي · جهاز لكل لاعب',
      copyCode: 'نسخ الرمز',
      copiedToast: 'تم نسخ رمز الغرفة',
      joinRequestsHeading: 'طلبات الانضمام',
      wantsToJoin: (n) => `${n} عايز يدخل`,
      approve: (n) => `وافق على ${n}`,
      decline: (n) => `ارفض ${n}`,
      approveShort: 'قبول',
      declineShort: 'رفض',
      playersCount: (n) => `اللاعبين · ${n}`,
      hostYou: 'المضيف · أنت',
      connected: 'متصل',
      waitingPlayers: 'مستنيين اللاعبين. شارك كود الأوضة.',
      makeItYourGame: 'إعداد لعبتك',
      startWith: (n) => n === 2 ? 'ابدأ بلاعبين (٢)' : `ابدأ بـ ${n} لاعبين`,
      waitForAdmission: 'وافق على طلبات الانضمام أو ارفضها قبل البدء.',
      waitForPlayers: (range) => `العدد المطلوب للبدء: ${range}.`,
      readyToStart: 'الطاولة جاهزة · الأسرار تبقى خاصة على كل جهاز',
      settingsTitle: 'الإعدادات',
      settingsSubtitle: 'تُطبّق التغييرات فورًا وتبقى على هذا الجهاز.',
      languageLabel: 'اللغة',
      languageHelp: 'اختر لغة جميع الألعاب والشاشات.',
      langSystem: 'النظام',
      langSystemFull: 'لغة النظام',
      appearanceLabel: 'المظهر',
      appearanceHelp: 'اتبع إعداد الجهاز أو اختر المظهر الذي تفضّله.',
      appSystem: 'النظام',
      appLight: 'فاتح',
      appDark: 'داكن',
      a11yLabel: 'إمكانية الوصول',
      a11yHelp: 'اجعل اللعب أكثر راحة لك.',
      reducedMotionTitle: 'تقليل الحركة',
      reducedMotionDesc: 'حركة أقل. يُطبّق إعداد تقليل الحركة في جهازك دائمًا.',
      settingsSaveFailed: 'تعذّر حفظ هذا الإعداد. لا يزال اختيارك السابق مفعّلًا.',
      resumeFailEyebrow: 'الاسترداد غير متاح',
      resumeFailTitle: 'تعذّر فتح هذه اللعبة المحفوظة.',
      resumeFailBody: 'ملف الحفظ مفقود أو تالف أو يعود لإصدار غير متوافق. يمكنك إعادة المحاولة أو حذف هذا الحفظ نهائيًا أو العودة للألعاب.',
      resumeFailDiscard: 'حذف اللعبة المحفوظة',
      backToGames: 'العودة إلى الألعاب',
      deleteTitle: 'حذف الجلسة المحفوظة؟',
      deleteLocalBody: 'سيُحذف هذا اللعب المحفوظ من هذا الجهاز فقط. لن تتأثر الألعاب المحفوظة الأخرى أو الإعدادات. لا يمكن التراجع عن الحذف.',
      deleteMpBody: 'سيُحذف إذن عودتك المحفوظ على هذا الجهاز. لن تنتهي الغرفة للاعبين الآخرين، وقد لا تتمكن من استعادة مقعدك. لا يمكن التراجع عن الحذف.',
      keepSession: 'الاحتفاظ بالجلسة',
      reconnectingTitle: 'بنعيد الاتصال بأمان',
      reconnectingBody: 'مكانك محفوظ لمدة دقيقتين بحد أقصى. خليك على نفس الواي فاي. الشاشات الخاصة متغطية لحد ما الترابيزة تتزامن.',
      privateCoverBadge: 'شاشتك الخاصة متغطية',
      tableEndedTitle: 'الترابيزة دي خلصت',
      tableEndedBody: 'لاعب أساسي أو المضيف خرج. مفيش نقط جديدة اتحسبت ولا أسرار جولة ناقصة اتكشفت.',
      exitHostTitle: 'إنهاء الغرفة؟',
      exitHostBody: 'مغادرتك بصفتك المضيف تنهي هذه الغرفة للجميع، ولا يمكن استئناف جلسة اللعب الجماعي هذه.',
      exitHostConfirm: 'إنهاء الغرفة والمغادرة',
      exitPeerTitle: 'مغادرة هذه الغرفة؟',
      exitPeerBody: 'ستُحذف عضويتك وبيانات إعادة الانضمام نهائيًا، ولن تتمكن من العودة إلى هذه الجلسة بعد المغادرة.',
      exitPeerConfirm: 'مغادرة الغرفة',
      stayInGame: 'البقاء في اللعبة',
      passAndPlayModalTitle: 'بدء التمرير واللعب',
      passAndPlayModalBody: 'من هنا يدخل بارلور إلى إعداد اللعبة المحلية. يركّز هذا العرض على الشاشات المشتركة فقط قبل بدء اللعب.',
      gotIt: 'العودة لاختيار الوضع',
      // Proposed Profile strings (Arabic)
      profileBadge: 'مقترح فقط',
      profileSubtitleGuest: 'وضع الضيف · لا يوجد ملف محلي محفوظ بعد',
      profileSubtitleSaved: 'محفوظ في هذا المتصفح · اسم عرض شكلي فقط',
      profilePlaytimeTitle: 'إجمالي وقت اللعب الفعلي',
      profilePlaytimeSub: 'الألعاب المكتملة فقط · تخزين محلي بالمتصفح',
      profileCompleted: 'مكتملة',
      profileWinsLosses: 'فوز / خسارة',
      profileTiesUnscored: 'تعادل / غير محتسب',
      profileCreateTitle: 'أنشئ ملفك المحلي',
      profileEditTitle: 'تعديل الملف المحلي',
      profileAvatarLabel: 'اختر رمزًا بسيطًا',
      profileSaveBtn: 'حفظ الملف المحلي',
      profileGuestBtn: 'المتابعة كضيف',
      profileCancelBtn: 'إلغاء',
      profilePrivacyNote: 'محفوظ محليًا على المتصفح فقط. اسم العرض شكلي ولا يرتبط أبدًا بتصريح الجهاز أو موافقة المضيف أو استرداد الجلسة.',
      profileEmptyTitle: 'لم تُسجَّل ألعاب مكتملة بعد',
      profileEmptyBody: 'يبدأ وقت اللعب والنتائج وتوزيع الألعاب من الصفر بصدق. لا يختلق بارلور إحصائيات أو تصنيفات عالمية أو مكافآت.',
      profileBreakdownTitle: 'التوزيع حسب اللعبة',
      profileBreakdownEmpty: 'يظهر التوزيع فور تسجيل جولات مكتملة.',
      profileHistoryTitle: 'سجل الألعاب الأخيرة',
      profileHistoryEmpty: 'لا توجد جولات مسجلة بعد.',
      profileFixtureKicker: 'بيانات عرض تجريبية · للتوضيح فقط',
      profileFixtureTitle: 'تسجيل نتيجة مكتملة توضيحية',
      profileFixtureNote: 'أداة عرض للموافقة على التصميم فقط — لا تدّعي قراءة إحصائيات فعلية من التطبيق. خروج الشاشة أو انقطاع الاتصال لا يُحسب خسارة أبدًا.',
      fixtureWin: '+ فوز (شبكة)',
      fixtureLoss: '+ خسارة (شبكة)',
      fixtureTie: '+ تعادل (شبكة)',
      fixtureUnscored: '+ غير محتسب (تمرير ولعب)',
      outcomeWin: 'فوز',
      outcomeLoss: 'خسارة',
      outcomeTie: 'تعادل',
      outcomeUnscored: 'غير محتسب',
      modeLanTag: 'شبكة محلية',
      modePassTag: 'تمرير ولعب',
      demoFixtureTag: 'نتيجة توضيحية',
      resetProfileBtn: 'إعادة ضبط الملف والإحصائيات المحلية',
      resetProfileTitle: 'إعادة ضبط الملف والإحصائيات؟',
      resetProfileBody: 'سيؤدي هذا لمسح اسم العرض والرمز ووقت اللعب وسجل الجولات التوضيحية نهائيًا من تخزين هذا المتصفح.',
      resetProfileConfirm: 'مسح البيانات المحلية',
      curNotPresentEyebrow: 'إضافة مقترحة فقط',
      curNotPresentTitle: 'لا توجد شاشة ملف شخصي في النسخة الحالية',
      curNotPresentBody: 'يحتوي تطبيق بارلور الحالي على تبويبين فقط (الألعاب والإعدادات) ويطلب إدخال اسم مؤقت للجلسة في كل مرة تستضيف أو تنضم لغرفة.',
      curNotPresentB1: 'لا يوجد اسم عرض أو رمز محفوظ على الجهاز',
      curNotPresentB2: 'لا توجد تعبئة تلقائية للاسم عند الاستضافة أو الانضمام',
      curNotPresentB3: 'لا يوجد وقت لعب فعلي أو توزيع ألعاب أو سجل جولات',
      curJumpName: 'قارن مع إدخال الاسم الحالي (خطوة ٤)',
      curJumpSettings: 'قارن مع الإعدادات الحالية (خطوة ٩)'
    }
  };

  // Screen definitions (All 9 existing Shared routes + Route 10 Proposed-Only Profile)
  const SCREENS = [
    {
      id: 'library', num: '1', label: 'Library', evidence: 'native',
      evidenceText: 'Native iOS/Android capture verified',
      rationale: [
        '<strong>Obsidian Charcoal + Illuminated Amber direction:</strong> Replaces the rejected indigo theme with near-black surfaces, warm amber-orange CTAs, and crisp two-tone typography modeled after the visual reference while staying 100% authentic to Parlor party games.',
        '<strong>Six brand-new minimalist game covers:</strong> Replaces all six rejected v2 3D prop covers with cohesive single-object silhouettes on uncluttered dark grounds — instantly distinguishable at 56×56px cards, carousel thumbs, and featured hero crops.',
        '<strong>Immersive featured hero + compact thumb-friendly list:</strong> Combines a swipe/tap featured spotlight (with prev/play/next transport) above a scannable thumb-friendly catalog list and floating pill bottom dock.'
      ],
      contractNote: 'Preserves exact 6-game catalog order, exact player ranges (Whodunit 6p, Mafia 5–16p, Last Light 2–6p, Dominoes 2–4p, Ghamza 3–12p, Word Impostor 3–12p), and metadata-only recovery.'
    },
    {
      id: 'mode-picker', num: '2', label: 'Mode Picker', evidence: 'native',
      evidenceText: 'Native iOS/Android capture verified (all 6 games)',
      rationale: [
        '<strong>Sharp dark-first hierarchy:</strong> Pairs the new minimalist cover silhouette with crisp mode pills and a single illuminated lead action without cluttered backdrops.',
        '<strong>Saved local seat preview:</strong> When a local Profile exists, surfaces a compact saved-seat strip explaining that Host/Join will auto-fill and skip duplicate name entry — with one-tap editing.',
        '<strong>Contract fidelity:</strong> Keeps Pass & Play strictly on Whodunit, Mafia, and Last Light, and Nearby-only on Dominoes, Ghamza, and Word Impostor without inventing Solo modes.'
      ],
      contractNote: 'Matches PlayModePickerScreen.kt registry capabilities; never invents Solo or local modes for multiplayer-only games.'
    },
    {
      id: 'permission', num: '3', label: 'Network Gate', evidence: 'native',
      evidenceText: 'Native iOS Simulator capture verified',
      rationale: [
        '<strong>Unified obsidian shell:</strong> Eliminates Current’s jarring green-to-amber surface jump while keeping Local Network privacy guarantees prominent (“No location data used · LAN only”).',
        '<strong>Smart flow continuation:</strong> Continuing with a saved local Profile auto-fills your display name and skips straight to Host Lobby or Room Code; guest mode proceeds to Name Entry.',
        '<strong>Honest error escalation:</strong> Distinct amber vs crimson pills separate unclassified LAN retry states from blocked iOS Local Network permission.'
      ],
      contractNote: 'Preserves P2pPermissionRationaleScreen.kt states (Default, FailureUnclassified, DeniedActionable) without claiming a timeout is a proven denial.'
    },
    {
      id: 'name-entry', num: '4', label: 'Player Name', evidence: 'native',
      evidenceText: 'Native iOS Simulator capture verified (+ keyboard)',
      rationale: [
        '<strong>Zero duplicate friction + easy override:</strong> When saved in Profile, the input pre-fills automatically (and default Host/Join flow skips this screen); players can still reach it via “Change name” to override per room or update their saved profile.',
        '<strong>Guest & create-profile friendly:</strong> First-time players can type a guest name for this room only OR toggle “Save to local Profile” to persist across future sessions.',
        '<strong>Cosmetic identity boundary:</strong> Explicitly clarifies that display name is never used for machine authorization, room admission trust, or session recovery.'
      ],
      contractNote: 'Matches NameInputScreen.kt Host vs Peer titles, 20-character limit, and keyboard-safe sticky CTA while demonstrating Proposed local prefill.'
    },
    {
      id: 'room-code', num: '5', label: 'Room Code', evidence: 'native',
      evidenceText: 'Native iOS Simulator + seeded Desktop verified',
      rationale: [
        '<strong>6-slot tactile LTR code display:</strong> Groups characters as XXX · XXX (forced LTR even in Arabic RTL) with warm amber active slot highlights and RoomInputPolicy alphabet clarity.',
        '<strong>Active seat strip on arrival:</strong> Because saved Profiles skip duplicate name entry, Join shows a compact “Playing as <Avatar> <Name> [Change name]” bar right above the code slots.',
        '<strong>Inline incompatibility recovery:</strong> Clear non-destructive error banner when a code belongs to another game or app version.'
      ],
      contractNote: 'Enforces real RoomInputPolicy.normalizeRoomCode (6 chars, ABCDEFGHJKLMNPQRSTUVWXYZ23456789, LTR isolated).'
    },
    {
      id: 'waiting', num: '6', label: 'Waiting / Discovery', evidence: 'recon',
      evidenceText: 'Reconstructed from current source (no capture)',
      rationale: [
        '<strong>Transparent 3-step LAN progress:</strong> Replaces Current’s bare centered spinner with a calm charcoal checklist (Local Wi-Fi → Host approval → Seated in lobby).',
        '<strong>Game & host anchor:</strong> Keeps the selected game’s minimalist cover and host display name visible so peers know they joined the right room.',
        '<strong>Safe retry & exit:</strong> Separates Retry from Leave on LAN errors without replaying actions or counting exits as losses.'
      ],
      contractNote: 'Reconstructed directly from HostedGameLobby.kt, PeerGameLobby.kt, and RoomGameStatus.kt (uncovered in native capture manifest).'
    },
    {
      id: 'lobby', num: '7', label: 'Host Lobby', evidence: 'recon',
      evidenceText: 'Reconstructed from source (+ seeded Desktop code card)',
      rationale: [
        '<strong>Room Pass banner + one-tap Copy:</strong> Frames the grouped LTR code (WX2 · Y3Z) in a high-contrast charcoal pass card with instant copy feedback.',
        '<strong>Saved host seat + quick rename:</strong> Shows your saved avatar and display name in the roster (with an inline “Change name” chip) while preserving opaque machine admission.',
        '<strong>Side-by-side admission queue & sticky Start:</strong> Approve/Decline buttons sit side-by-side so the roster remains visible above a sticky Start bar with live readiness status.'
      ],
      contractNote: 'Reconstructed from RoomGameLobbyUi.kt & LobbyComponents.kt; seeded Desktop capture covers only the invitation card (host-room-code-*).'
    },
    {
      id: 'recovery', num: '8', label: 'Recovery & Dialogs', evidence: 'desktop',
      evidenceText: 'Seeded Desktop evidence (Home Recovery); others reconstructed',
      rationale: [
        '<strong>Distinct minimalist game thumbs on Continue items:</strong> Makes local saves vs multiplayer rejoin access instantly distinguishable on dark charcoal surfaces.',
        '<strong>Safe destructive separation:</strong> Keeps Retry / Keep Session visually separated from Discard / Remove on Resume Failure and confirmation dialogs.',
        '<strong>Privacy-covered reconnect & no unfair loss penalty:</strong> Preserves full-screen blackout until synchronized; host/peer exit ends the table cleanly with zero points awarded and never logs a disconnect as a profile loss.'
      ],
      contractNote: 'Home Recovery has 1 seeded Desktop capture (recovery-en-light-1.0.png); Resume Failure, Delete Dialog, Reconnecting, and Table Ended are reconstructed from source. Recovery remains credential-based, never bound to display name.'
    },
    {
      id: 'settings', num: '9', label: 'Settings', evidence: 'desktop',
      evidenceText: 'Seeded Desktop evidence (320dp 2.0x fixtures)',
      rationale: [
        '<strong>Compact 3-up segmented controls:</strong> Eliminates Current’s multi-screen radio scroll so Language, Appearance (Dark default, Light usable), and Reduced Motion fit comfortably on one phone viewport.',
        '<strong>Unified obsidian & amber shell:</strong> Brings Settings into the exact same charcoal surface system and floating pill navigation dock as Games and Profile.',
        '<strong>Live immediate preview:</strong> Switching Language, Appearance, or Reduced Motion inside either phone updates the comparison stage live.'
      ],
      contractNote: 'Matches SettingsScreen.kt exact options: Language (System/English/العربية), Appearance (System/Light/Dark), and Reduced Motion toggle.'
    },
    {
      id: 'profile', num: '10', label: 'Profile', proposedOnly: true, evidence: 'proposed',
      evidenceText: 'Not in Current app · Proposed-only feature',
      rationale: [
        '<strong>Local Profile & Host/Join prefill (browser prototype):</strong> Create or edit a local display name + minimalist emblem avatar persisted in browser storage across reloads. Auto-fills Host and Join and skips duplicate name entry by default while keeping “Change name” and guest mode one tap away.',
        '<strong>Honest local activity & explicit demo fixture:</strong> Shows total active playtime, completed games, wins/losses, ties/unscored, per-game breakdown bars, and recent history — starting honestly at zero on first use, with an explicit illustrative demo fixture and confirmed local reset.',
        '<strong>Production architecture implications:</strong> (1) <em>Pass & Play multi-person ownership:</em> a shared phone represents multiple people, so rounds default to Unscored/Shared unless explicitly claimed; (2) <em>Authoritative results only:</em> commit LAN outcomes only from host/engine completion events; (3) <em>Exits/disconnects ≠ losses:</em> screen exit, Wi-Fi drops, or host-ended tables never count as a loss; (4) <em>No auth binding:</em> display name stays strictly cosmetic and never governs machine authorization or recovery.'
      ],
      contractNote: 'Approval prototype scope only (persisted in localStorage, not production Android/iOS). Current App column explicitly marks this screen as Proposed-only with zero fabricated production parity.'
    }
  ];

  // Fixture friends pool for interactive lobby admission
  const EXTRA_FRIENDS = [
    { id: 'f4', en: 'Omar', ar: 'عمر' },
    { id: 'f5', en: 'Yasmine', ar: 'ياسمين' },
    { id: 'f6', en: 'Karim', ar: 'كريم' },
    { id: 'f7', en: 'Hana', ar: 'هنا' }
  ];

  // =========================================================================
  // Local Browser Storage Persistence for Proposed Profile & Illustrative Stats
  // =========================================================================

  const STORAGE_KEY = 'parlor_shared_demo_v3_profile_v1';

  function emptyProfileStore() {
    return {
      profile: null,
      stats: { history: [] }
    };
  }

  function loadProfileStore() {
    try {
      const raw = window.localStorage.getItem(STORAGE_KEY);
      if (!raw) return emptyProfileStore();
      const parsed = JSON.parse(raw);
      if (!parsed || typeof parsed !== 'object') return emptyProfileStore();
      const profile = parsed.profile && typeof parsed.profile.displayName === 'string' && parsed.profile.displayName.trim()
        ? {
            displayName: parsed.profile.displayName.trim().slice(0, 20),
            avatarId: AVATARS.some((a) => a.id === parsed.profile.avatarId) ? parsed.profile.avatarId : 'lantern',
            updatedAt: Number(parsed.profile.updatedAt) || Date.now()
          }
        : null;
      const history = parsed.stats && Array.isArray(parsed.stats.history)
        ? parsed.stats.history.filter((h) => h && GAMES.some((g) => g.id === h.gameId) && ['win', 'loss', 'tie', 'unscored'].includes(h.outcome)).slice(0, 50)
        : [];
      return { profile, stats: { history } };
    } catch (_) {
      return emptyProfileStore();
    }
  }

  function saveProfileStore(store) {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
    } catch (_) {
      // Ignore storage quota / private mode failures cleanly
    }
  }

  function clearProfileStore() {
    profileStore = emptyProfileStore();
    try {
      window.localStorage.removeItem(STORAGE_KEY);
    } catch (_) {
      // Ignore
    }
  }

  let profileStore = loadProfileStore();

  function computeProfileStats() {
    const history = profileStore.stats.history || [];
    let totalMinutes = 0;
    let wins = 0;
    let losses = 0;
    let ties = 0;
    let unscored = 0;
    const byGame = {};

    history.forEach((entry) => {
      totalMinutes += Number(entry.durationMin) || 0;
      if (entry.outcome === 'win') wins++;
      else if (entry.outcome === 'loss') losses++;
      else if (entry.outcome === 'tie') ties++;
      else unscored++;

      if (!byGame[entry.gameId]) {
        byGame[entry.gameId] = { gameId: entry.gameId, total: 0, wins: 0, losses: 0, ties: 0, unscored: 0, minutes: 0 };
      }
      const b = byGame[entry.gameId];
      b.total++;
      b.minutes += Number(entry.durationMin) || 0;
      if (entry.outcome === 'win') b.wins++;
      else if (entry.outcome === 'loss') b.losses++;
      else if (entry.outcome === 'tie') b.ties++;
      else b.unscored++;
    });

    const completed = history.length;
    const breakdown = Object.values(byGame)
      .sort((a, b) => b.total - a.total || b.minutes - a.minutes)
      .map((item) => Object.assign({}, item, {
        pct: completed > 0 ? Math.round((item.total / completed) * 100) : 0
      }));

    return { totalMinutes, completed, wins, losses, ties, unscored, breakdown, history };
  }

  function formatPlaytime(totalMin, locale) {
    const m = Math.max(0, Math.round(totalMin));
    const h = Math.floor(m / 60);
    const rem = m % 60;
    if (locale === 'ar') {
      if (h === 0) return `${rem} د`;
      return `${h} س ${rem} د`;
    }
    if (h === 0) return `${rem}m`;
    return `${h}h ${rem}m`;
  }

  const DEFAULT_STATE = () => {
    const savedName = profileStore.profile ? profileStore.profile.displayName : '';
    const savedAvatar = profileStore.profile ? profileStore.profile.avatarId : 'lantern';
    return {
      screen: 'library',
      locale: 'en',
      theme: 'dark',
      viewport: 'standard',
      compare: window.innerWidth < 960 ? 'proposed' : 'side',
      currentView: 'interactive',
      featuredGame: 'last-light',
      selectedGame: 'whodunit',
      filter: 'all',
      role: 'host',
      permissionState: 'ready',
      playerName: savedName,
      saveNameToProfile: true,
      skippedNameEntry: false,
      keyboardOpen: false,
      roomCode: '',
      codeError: null,
      waitingState: 'peer-awaiting-host',
      lobbyCode: 'WX2Y3Z',
      lobbyPreset: 0,
      lobbyConnected: [
        { id: 'p1', en: 'Tarek', ar: 'طارق' },
        { id: 'p2', en: 'Salma', ar: 'سلمى' }
      ],
      lobbyPending: [
        { id: 'q1', en: 'Sara', ar: 'سارة' },
        { id: 'q2', en: 'Mazen', ar: 'مازن' }
      ],
      extraFriendIdx: 0,
      homeShowSaved: false,
      homeRecoveryLoading: false,
      homeRecoveryUnavailable: false,
      savedLocal: true,
      savedMp: true,
      recoverySub: 'home',
      modal: null,
      settingsLang: 'en',
      settingsApp: 'dark',
      reducedMotion: false,
      settingsSaveError: false,
      profileEditing: !profileStore.profile,
      profileDraftName: savedName,
      profileDraftAvatar: savedAvatar,
      fixtureGameId: 'egyptian-dominoes',
      toast: null
    };
  };

  let state = DEFAULT_STATE();
  let toastTimer = null;

  // Helpers
  function esc(str) {
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function t() {
    return STR[state.locale];
  }

  function currentGame() {
    return GAMES.find((g) => g.id === state.selectedGame) || GAMES[0];
  }

  function featuredGameObj() {
    return GAMES.find((g) => g.id === state.featuredGame) || GAMES[2];
  }

  function formatPlayerRange(game) {
    const s = t();
    return game.minPlayers === game.maxPlayers
      ? s.playersExact(game.minPlayers)
      : s.playersRange(game.minPlayers, game.maxPlayers);
  }

  // Exact RoomInputPolicy.normalizeRoomCode from RoomInputPolicy.kt
  const ROOM_CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  function normalizeRoomCode(raw) {
    let out = '';
    const upper = String(raw || '').toUpperCase();
    for (let i = 0; i < upper.length && out.length < 6; i++) {
      if (ROOM_CODE_ALPHABET.indexOf(upper[i]) !== -1) {
        out += upper[i];
      }
    }
    return out;
  }

  function isValidRoomCode(code) {
    return code.length === 6 && normalizeRoomCode(code) === code;
  }

  function isValidName(name) {
    return String(name || '').trim().length >= 1;
  }

  function announce(msg) {
    const el = document.getElementById('live-announcer');
    if (el) {
      el.textContent = '';
      window.setTimeout(() => { el.textContent = msg; }, 20);
    }
  }

  function showToast(msg) {
    state.toast = msg;
    announce(msg);
    if (toastTimer) window.clearTimeout(toastTimer);
    renderDevices();
    toastTimer = window.setTimeout(() => {
      state.toast = null;
      renderDevices();
    }, 2400);
  }

  function hostDisplayName() {
    const trimmed = state.playerName.trim();
    if (trimmed) return trimmed;
    if (profileStore.profile && profileStore.profile.displayName) return profileStore.profile.displayName;
    return state.locale === 'ar' ? 'نادية' : 'Nadia';
  }

  // Resolve best verified capture from CAPTURE_INDEX for the Current column
  function resolveCapture() {
    let key = null;
    if (state.screen === 'profile') return null;
    if (state.screen === 'library' && state.filter === 'all' && !state.homeShowSaved && !state.homeRecoveryLoading && !state.homeRecoveryUnavailable) {
      key = 'library';
    } else if (state.screen === 'mode-picker') {
      key = 'mode-picker.' + state.selectedGame;
    } else if (state.screen === 'permission' && state.permissionState === 'ready') {
      key = state.role === 'host' ? 'host-permission' : 'join-permission';
    } else if (state.screen === 'name-entry') {
      key = state.keyboardOpen ? 'keyboard-entry' : 'name-entry';
    } else if (state.screen === 'room-code' && !state.codeError) {
      key = 'room-code-entry';
    } else if (state.screen === 'lobby') {
      key = 'host-lobby-card';
    } else if (state.screen === 'recovery' && state.recoverySub === 'home') {
      key = 'recovery';
    } else if (state.screen === 'settings' && !state.settingsSaveError) {
      key = 'settings';
    }

    if (!key || !CAPTURE_INDEX[key]) return null;
    const pool = CAPTURE_INDEX[key];
    const vp = state.viewport;
    const loc = state.locale;
    const th = state.theme;
    const candidates = [
      `${vp}|${loc}|${th}`,
      `standard|${loc}|${th}`,
      `${vp}|${loc}|light`,
      `standard|${loc}|light`,
      `${vp}|en|${th}`,
      `standard|en|${th}`,
      `desktop|${loc}|${th}`,
      `desktop|${loc}|light`,
      `desktop|en|light`,
      `standard|en|light`
    ];
    for (let i = 0; i < candidates.length; i++) {
      if (pool[candidates[i]]) {
        return Object.assign({ exactMatch: candidates[i] === `${vp}|${loc}|${th}`, logicalKey: key }, pool[candidates[i]]);
      }
    }
    const firstKey = Object.keys(pool)[0];
    return firstKey ? Object.assign({ exactMatch: false, logicalKey: key }, pool[firstKey]) : null;
  }

  function effectiveEvidence() {
    if (state.screen === 'profile') {
      return { kind: 'proposed', text: 'Not in Current app · Proposed-only' };
    }
    const cap = resolveCapture();
    const def = SCREENS.find((s) => s.id === state.screen);
    if (state.screen === 'library' && (state.filter !== 'all' || state.homeRecoveryLoading || state.homeRecoveryUnavailable)) {
      return { kind: 'recon', text: 'Reconstructed from current source (filter/loading state)' };
    }
    if (state.screen === 'library' && state.homeShowSaved) {
      return { kind: 'desktop', text: 'Seeded Desktop evidence (Home Recovery)' };
    }
    if (state.screen === 'permission' && state.permissionState !== 'ready') {
      return { kind: 'recon', text: 'Reconstructed from current source (denied/error state)' };
    }
    if (state.screen === 'recovery' && state.recoverySub !== 'home') {
      return { kind: 'recon', text: 'Reconstructed from current source (no capture)' };
    }
    if (state.screen === 'lobby') {
      return { kind: 'recon', text: 'Reconstructed from source (+ seeded Desktop code card)' };
    }
    if (cap && cap.isNative) {
      return { kind: 'native', text: def.evidenceText };
    }
    if (cap && !cap.isNative) {
      return { kind: 'desktop', text: def.evidenceText };
    }
    return { kind: def.evidence, text: def.evidenceText };
  }

  // =========================================================================
  // Simulated Keyboard & Shared Dialogs
  // =========================================================================

  function renderSimulatedKeyboard() {
    if (!state.keyboardOpen) return '';
    const rows = state.locale === 'ar'
      ? [
          ['ض', 'ص', 'ث', 'ق', 'ف', 'غ', 'ع', 'ه', 'خ', 'ح'],
          ['ش', 'س', 'ي', 'ب', 'ل', 'ا', 'ت', 'ن', 'م', 'ك'],
          ['ئ', 'ء', 'ؤ', 'ر', 'لا', 'ى', 'ة', 'و', 'ز', '⌫']
        ]
      : [
          ['Q', 'W', 'E', 'R', 'T', 'Y', 'U', 'I', 'O', 'P'],
          ['A', 'S', 'D', 'F', 'G', 'H', 'J', 'K', 'L'],
          ['Z', 'X', 'C', 'V', 'B', 'N', 'M', '⌫']
        ];
    return `<div class="sim-keyboard" aria-hidden="true">
      ${rows.map((r) => `<div class="sim-kb-row">${r.map((k) => `<span class="sim-kb-key">${k}</span>`).join('')}</div>`).join('')}
      <div class="sim-kb-row"><span class="sim-kb-key sim-kb-space">${state.locale === 'ar' ? 'مسافة · لوحة افتراضية' : 'space · simulated keyboard'}</span></div>
    </div>`;
  }

  function renderModal(variant) {
    if (!state.modal) return '';
    if (state.modal === 'reset-profile' && variant === 'current') return '';
    const s = t();
    const isPro = variant === 'proposed';
    const game = currentGame();
    let title = '';
    let body = '';
    let primaryLabel = '';
    let primaryAction = '';
    let primaryDanger = false;
    let cancelLabel = '';

    if (state.modal === 'delete-local' || state.modal === 'delete-mp') {
      title = s.deleteTitle;
      body = state.modal === 'delete-local'
        ? `${s.resumeGame(GAMES[0].title[state.locale])} — ${s.onThisPhone}. ${s.deleteLocalBody}`
        : `${s.rejoinMp} — ${s.rejoinSub} ${s.deleteMpBody}`;
      primaryLabel = s.remove;
      primaryAction = state.modal === 'delete-local' ? 'confirm-delete-local' : 'confirm-delete-mp';
      primaryDanger = true;
      cancelLabel = s.keepSession;
    } else if (state.modal === 'exit-host') {
      title = s.exitHostTitle;
      body = s.exitHostBody;
      primaryLabel = s.exitHostConfirm;
      primaryAction = 'confirm-exit-room';
      primaryDanger = true;
      cancelLabel = s.stayInGame;
    } else if (state.modal === 'exit-peer') {
      title = s.exitPeerTitle;
      body = s.exitPeerBody;
      primaryLabel = s.exitPeerConfirm;
      primaryAction = 'confirm-exit-room';
      primaryDanger = true;
      cancelLabel = s.stayInGame;
    } else if (state.modal === 'pass-and-play-preview') {
      title = `${game.title[state.locale]} · ${s.passAndPlayModalTitle}`;
      body = s.passAndPlayModalBody;
      primaryLabel = s.gotIt;
      primaryAction = 'close-modal';
      primaryDanger = false;
      cancelLabel = '';
    } else if (state.modal === 'reset-profile') {
      title = s.resetProfileTitle;
      body = s.resetProfileBody;
      primaryLabel = s.resetProfileConfirm;
      primaryAction = 'confirm-reset-profile';
      primaryDanger = true;
      cancelLabel = s.profileCancelBtn;
    }

    const primaryCls = isPro
      ? (primaryDanger ? 'pro-btn pro-btn-danger' : 'pro-btn pro-btn-primary')
      : (primaryDanger ? 'cur-btn-danger' : 'cur-btn-amber');
    const cancelCls = isPro ? 'pro-btn pro-btn-secondary' : 'cur-btn-amber-ghost';

    return `<div class="app-modal-scrim" role="dialog" aria-modal="true" aria-label="${esc(title)}">
      <div class="app-modal-box">
        <h3 class="${isPro ? 'pro-h2' : 'cur-h2'}">${esc(title)}</h3>
        <p class="${isPro ? 'pro-lead' : 'cur-muted-note'}">${esc(body)}</p>
        <div class="app-modal-actions">
          <button type="button" class="${primaryCls}" data-act="${primaryAction}">${esc(primaryLabel)}</button>
          ${cancelLabel ? `<button type="button" class="${cancelCls}" data-act="close-modal">${esc(cancelLabel)}</button>` : ''}
        </div>
      </div>
    </div>`;
  }

  // =========================================================================
  // CURRENT APP RENDERER (Faithful to actual Parlor captures + Kotlin source)
  // =========================================================================

  function renderCurrentBottomBar(activeTab) {
    const s = t();
    return `<nav class="cur-bottom-bar" role="tablist" aria-label="Navigation">
      <button type="button" class="cur-tab-btn" role="tab" aria-selected="${activeTab === 'games'}" data-act="nav-games">
        ${ICONS.games}
        <span class="cur-tab-label">${esc(s.gamesTab)}</span>
      </button>
      <button type="button" class="cur-tab-btn" role="tab" aria-selected="${activeTab === 'settings'}" data-act="nav-settings">
        ${ICONS.settings}
        <span class="cur-tab-label">${esc(s.settingsTab)}</span>
      </button>
    </nav>`;
  }

  function renderCurrentHome(forceRecovery) {
    const s = t();
    const showRecovery = forceRecovery || state.homeShowSaved;
    const filtered = state.filter === 'empty'
      ? []
      : GAMES.filter((g) => state.filter === 'all' || (state.filter === 'local' ? g.supportsLocal : g.supportsLan));

    let recoveryHtml = '';
    if (state.homeRecoveryLoading) {
      recoveryHtml = `<div class="cur-rec-section"><p class="cur-muted-note">${esc(s.recoveryChecking)}</p></div>`;
    } else if (state.homeRecoveryUnavailable) {
      recoveryHtml = `<div class="cur-rec-section"><div class="cur-leg-card">
        <strong class="cur-rec-title">${esc(s.recoveryUnavailTitle)}</strong>
        <p class="cur-muted-note">${esc(s.recoveryUnavailBody)}</p>
        <button type="button" class="cur-btn-lib" data-act="retry-recovery">${esc(s.checkAgain)}</button>
      </div></div>`;
    } else if (showRecovery && (state.savedLocal || state.savedMp)) {
      recoveryHtml = `<section class="cur-rec-section" aria-label="${esc(s.continueEyebrow)}">
        <div class="cur-rec-header">
          <span class="cur-rec-eyebrow">${esc(s.continueEyebrow)}</span>
          <span class="cur-rec-sub">${esc(s.savedOnDevice)}</span>
        </div>
        ${state.savedLocal ? `<div class="cur-rec-tile">
          <button type="button" class="cur-rec-tap" data-act="open-resume-failure">
            <span class="cur-rec-title">${esc(s.resumeGame(GAMES[0].title[state.locale]))}</span>
            <span class="cur-rec-meta">${esc(s.onThisPhone)}</span>
          </button>
          <button type="button" class="cur-rec-remove" data-act="open-delete-local">${esc(s.remove)}</button>
        </div>` : ''}
        ${state.savedMp ? `<div class="cur-rec-tile">
          <button type="button" class="cur-rec-tap" data-act="open-reconnecting">
            <span class="cur-rec-title">${esc(s.rejoinMp)}</span>
            <span class="cur-rec-meta">${esc(s.rejoinSub)}</span>
          </button>
          <button type="button" class="cur-rec-remove" data-act="open-delete-mp">${esc(s.remove)}</button>
        </div>` : ''}
      </section>`;
    }

    const cardsHtml = filtered.length === 0
      ? `<div class="cur-empty-box">
          <h3 class="cur-h2">${esc(s.emptyTitle)}</h3>
          <p class="cur-muted-note">${esc(s.emptyBody)}</p>
        </div>`
      : `<div class="cur-grid">${filtered.map((g) => `<button type="button" class="cur-game-card" data-act="select-game" data-game="${g.id}">
          <div class="art-box cur-game-art art-${g.id}">${ARTWORK_SVG[g.id]}</div>
          <div class="cur-game-body">
            <span class="cur-card-title">${esc(g.title[state.locale])}</span>
            <span class="cur-card-tag">${esc(g.tagline[state.locale])}</span>
            <span class="cur-card-meta">
              <span class="cur-card-players">${esc(formatPlayerRange(g))}</span>
              <span class="cur-card-modes">${esc(g.supportsLocal ? s.localAndLan : s.nearbyOnly)}</span>
            </span>
          </div>
        </button>`).join('')}</div>`;

    return `<div class="app-scroll cur-surface-lib">
      <div class="cur-pad">
        <div class="cur-brand-row">
          <span class="cur-mark">${ICONS.flame}</span>
          <span class="cur-brand-name">${esc(s.appName)}</span>
        </div>
        ${recoveryHtml}
        <div class="cur-section-head">
          <h2 class="cur-h1">${esc(s.libraryTitle)}</h2>
          <span class="cur-count">${esc(s.gamesCount(filtered.length))}</span>
        </div>
        <div class="cur-chips" role="group" aria-label="Catalog filter">
          <button type="button" class="cur-chip" data-act="set-filter" data-filter="all" aria-pressed="${state.filter === 'all'}">${esc(s.filterAll)}</button>
          <button type="button" class="cur-chip" data-act="set-filter" data-filter="local" aria-pressed="${state.filter === 'local'}">${esc(s.filterLocal)}</button>
          <button type="button" class="cur-chip" data-act="set-filter" data-filter="nearby" aria-pressed="${state.filter === 'nearby'}">${esc(s.filterNearby)}</button>
        </div>
        ${cardsHtml}
      </div>
    </div>
    ${renderCurrentBottomBar('games')}`;
  }

  function renderCurrentModePicker() {
    const s = t();
    const g = currentGame();
    return `<div class="app-scroll cur-surface-lib">
      <div class="cur-pad">
        <div class="cur-back-row">
          <button type="button" class="cur-circle-back" data-act="go-library" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
          <span class="cur-eyebrow">${esc(s.setupEyebrow)}</span>
        </div>
        <div class="cur-picker-hero">
          <div class="art-box cur-picker-thumb art-${g.id}">${ARTWORK_SVG[g.id]}</div>
          <div>
            <h2 class="cur-h1">${esc(g.title[state.locale])}</h2>
            <div class="cur-count">${esc(formatPlayerRange(g))}</div>
          </div>
        </div>
        ${g.supportsLocal ? `
          <div class="cur-section-rule"><span class="cur-h2">${esc(s.onePhone)}</span></div>
          <button type="button" class="cur-mode-card" data-act="choose-pass-and-play">
            <span class="cur-mode-glyph">${ICONS.pass}</span>
            <span>
              <span class="cur-mode-title">${esc(s.passAndPlay)}</span>
              <span class="cur-mode-body">${esc(s.passAndPlayBody)}</span>
            </span>
          </button>
          <p class="cur-muted-note">${esc(s.soloUnavailable)}</p>
        ` : ''}
        <div class="cur-section-rule"><span class="cur-h2">${esc(s.nearbyPhones)}</span></div>
        <p class="cur-muted-note">${esc(s.lanNote)}</p>
        <button type="button" class="cur-mode-card" data-act="choose-host">
          <span class="cur-mode-glyph">${ICONS.host}</span>
          <span>
            <span class="cur-mode-title">${esc(s.hostTitle)}</span>
            <span class="cur-mode-body">${esc(s.hostBody)}</span>
          </span>
        </button>
        <button type="button" class="cur-mode-card" data-act="choose-join">
          <span class="cur-mode-glyph">${ICONS.join}</span>
          <span>
            <span class="cur-mode-title">${esc(s.joinTitle)}</span>
            <span class="cur-mode-body">${esc(s.joinBody)}</span>
          </span>
        </button>
      </div>
    </div>`;
  }

  function renderCurrentPermission() {
    const s = t();
    const ey = state.permissionState === 'blocked'
      ? s.permBlockedEyebrow
      : state.permissionState === 'unclassified' ? s.permDeniedEyebrow : s.permEyebrow;
    const body = state.permissionState === 'blocked'
      ? s.permBlockedBody
      : state.permissionState === 'unclassified' ? s.permDeniedBody : s.permBody;
    const isErr = state.permissionState !== 'ready';
    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-leg-center">
        <span class="cur-eyebrow cur-eyebrow-amber">${esc(ey)}</span>
        <h2 class="cur-leg-h1">${esc(s.permTitle)}</h2>
        <div class="cur-leg-hero-card">${esc(body)}</div>
        ${isErr ? `<button type="button" class="cur-btn-amber" data-act="sim-open-settings">${esc(s.openAppSettings)}</button>
          <button type="button" class="cur-btn-amber-sec" data-act="perm-continue">${esc(s.continueBtn)}</button>`
        : `<button type="button" class="cur-btn-amber" data-act="perm-continue">${esc(s.continueBtn)}</button>`}
        <button type="button" class="cur-btn-amber-ghost" data-act="go-mode-picker">${esc(s.backBtn)}</button>
      </div>
    </div>`;
  }

  function renderCurrentNameEntry() {
    const s = t();
    const g = currentGame();
    const isHost = state.role === 'host';
    const valid = isValidName(state.playerName);
    return `<div class="cur-entry-wrap cur-surface-lib">
      <div class="cur-entry-main">
        <div class="cur-back-row">
          <button type="button" class="cur-circle-back" data-act="go-permission" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
          <span class="cur-eyebrow cur-eyebrow-green">${esc(g.title[state.locale])}</span>
        </div>
        <h2 class="cur-h1">${esc(isHost ? s.nameTitleHost : s.nameTitlePeer)}</h2>
        <p class="cur-muted-note">${esc(s.nameHelp)}</p>
        <label class="sr-only" for="cur-name-input">${esc(s.nameField)}</label>
        <input id="cur-name-input" class="cur-input" type="text" maxlength="20" autocomplete="off"
          placeholder="${esc(s.nameField)}" value="${esc(state.playerName)}" data-input="name">
      </div>
      <div class="cur-sticky-bottom">
        <button type="button" class="cur-btn-lib" data-act="submit-name" data-submit-name="1" ${valid ? '' : 'disabled'}>${esc(isHost ? s.continueToTable : s.continueToCode)}</button>
      </div>
      ${renderSimulatedKeyboard()}
    </div>`;
  }

  function renderCurrentRoomCode() {
    const s = t();
    const g = currentGame();
    const valid = isValidRoomCode(state.roomCode);
    return `<div class="cur-entry-wrap cur-surface-lib">
      <div class="cur-entry-main">
        <div class="cur-back-row">
          <button type="button" class="cur-circle-back" data-act="go-name-entry" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
          <span class="cur-eyebrow cur-eyebrow-green">${esc(g.title[state.locale])}</span>
        </div>
        <h2 class="cur-h1">${esc(s.joinTitle)}</h2>
        <p class="cur-muted-note">${esc(s.lanNote)}</p>
        <label class="sr-only" for="cur-code-input">${esc(s.joinCodeField)}</label>
        <input id="cur-code-input" class="cur-input cur-input-code mono-ltr" type="text" maxlength="6" autocomplete="off"
          placeholder="${esc(s.joinCodeField)}" value="${esc(state.roomCode)}" data-input="code">
        <p class="cur-muted-note">${esc(s.joinCodeHelp)}</p>
        <p class="cur-muted-note">${esc(s.joinCodeApproval)}</p>
        ${state.codeError ? `<div class="cur-banner-err" role="alert">${esc(s.roomIncompatible)}</div>` : ''}
      </div>
      <div class="cur-sticky-bottom">
        <button type="button" class="cur-btn-lib" data-act="submit-code" data-submit-code="1" ${valid ? '' : 'disabled'}>${esc(s.findRoom)}</button>
      </div>
      ${renderSimulatedKeyboard()}
    </div>`;
  }

  function renderCurrentWaiting() {
    const s = t();
    let title = s.waitHostTitle;
    let body = s.hostedBy(hostDisplayName());
    let showRetry = false;
    if (state.waitingState === 'host-opening') {
      title = s.openingTable;
      body = '';
    } else if (state.waitingState === 'peer-finding') {
      title = s.connectingRoom;
      body = '';
    } else if (state.waitingState === 'connection-error') {
      title = s.roomErrorTitle;
      body = s.roomErrorBody;
      showRetry = true;
    }
    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-leg-center">
        ${!showRetry ? '<div class="cur-spinner" aria-hidden="true"></div>' : ''}
        <h2 class="cur-leg-h1">${esc(title)}</h2>
        ${body ? `<p class="cur-muted-note">${esc(body)}</p>` : ''}
        ${showRetry ? `<button type="button" class="cur-btn-amber" data-act="retry-waiting">${esc(s.tryAgain)}</button>` : ''}
        <button type="button" class="cur-btn-amber-sec" data-act="open-exit-modal">${esc(s.leaveBtn)}</button>
      </div>
    </div>`;
  }

  function renderCurrentLobby() {
    const s = t();
    const g = currentGame();
    const count = state.lobbyConnected.length + 1;
    const inRange = count >= g.minPlayers && count <= g.maxPlayers;
    const canStart = state.lobbyPending.length === 0 && inRange;
    const startHint = state.lobbyPending.length > 0
      ? s.waitForAdmission
      : !inRange ? s.waitForPlayers(formatPlayerRange(g)) : null;

    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-lobby-stack">
        <div class="cur-leg-hero-card">
          <h2 class="cur-h2">${esc(s.lobbyWelcome)}</h2>
          <p class="cur-muted-note">${esc(s.roomCodeLabel)}</p>
          <div class="cur-room-code-text mono-ltr">${esc(state.lobbyCode)}</div>
          <p>${esc(s.hostedBy(hostDisplayName()))}</p>
          <p class="cur-muted-note">${esc(s.lobbyWelcomeBody)}</p>
        </div>

        ${state.lobbyPending.length > 0 ? `<h3 class="cur-h2">${esc(s.joinRequestsHeading)}</h3>` : ''}
        ${state.lobbyPending.map((req) => `<div class="cur-leg-card">
          <p>${esc(s.wantsToJoin(req[state.locale]))}</p>
          <div class="app-modal-actions">
            <button type="button" class="cur-btn-amber" data-act="approve-req" data-req="${req.id}">${esc(s.approve(req[state.locale]))}</button>
            <button type="button" class="cur-btn-amber-sec" data-act="decline-req" data-req="${req.id}">${esc(s.decline(req[state.locale]))}</button>
          </div>
        </div>`).join('')}

        <div class="cur-leg-card">
          <h3 class="cur-h2">${esc(s.playersCount(count))}</h3>
          <div class="cur-roster-line"><span>${esc(hostDisplayName())}</span><span class="cur-muted-note">${esc(s.hostYou)}</span></div>
          ${state.lobbyConnected.map((p) => `<div class="cur-roster-line"><span>${esc(p[state.locale])}</span><span class="cur-muted-note">${esc(s.connected)}</span></div>`).join('')}
          ${state.lobbyConnected.length === 0 ? `<p class="cur-muted-note">${esc(s.waitingPlayers)}</p>` : ''}
        </div>

        <h3 class="cur-h2">${esc(s.makeItYourGame)}</h3>
        <div class="cur-leg-card">
          ${g.preset[state.locale].map((label, idx) => `<button type="button" class="cur-radio-row" role="radio" aria-checked="${state.lobbyPreset === idx}" data-act="set-preset" data-preset="${idx}">
            <span>${esc(label)}</span><span class="cur-radio-dot" aria-hidden="true"></span>
          </button>`).join('')}
        </div>

        ${startHint ? `<p class="cur-muted-note">${esc(startHint)}</p>` : ''}
        <button type="button" class="cur-btn-amber" data-act="start-table" ${canStart ? '' : 'disabled'}>${esc(s.startWith(count))}</button>
        <button type="button" class="cur-btn-amber-sec" data-act="open-exit-modal">${esc(s.leaveBtn)}</button>
      </div>
    </div>`;
  }

  function renderCurrentRecovery() {
    const s = t();
    if (state.recoverySub === 'home' || state.recoverySub === 'delete-local' || state.recoverySub === 'delete-mp') {
      return renderCurrentHome(true);
    }
    if (state.recoverySub === 'failure') {
      return `<div class="app-scroll cur-surface-leg">
        <div class="cur-leg-center">
          <span class="cur-eyebrow cur-eyebrow-amber">${esc(s.resumeFailEyebrow)}</span>
          <h2 class="cur-leg-h1">${esc(s.resumeFailTitle)}</h2>
          <p class="cur-muted-note">${esc(s.resumeFailBody)}</p>
          <button type="button" class="cur-btn-amber" data-act="sim-retry-save">${esc(s.tryAgain)}</button>
          <button type="button" class="cur-btn-amber-ghost" data-act="open-delete-local">${esc(s.resumeFailDiscard)}</button>
          <button type="button" class="cur-btn-amber-ghost" data-act="go-library">${esc(s.backToGames)}</button>
        </div>
      </div>`;
    }
    if (state.recoverySub === 'reconnecting') {
      return `<div class="cur-cover-screen">
        <div class="cur-spinner" aria-hidden="true"></div>
        <h2 class="cur-leg-h1">${esc(s.reconnectingTitle)}</h2>
        <p class="cur-muted-note">${esc(s.reconnectingBody)}</p>
        <button type="button" class="cur-btn-amber-sec" data-act="go-library">${esc(s.leaveBtn)}</button>
      </div>`;
    }
    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-leg-center">
        <h2 class="cur-leg-h1">${esc(s.tableEndedTitle)}</h2>
        <p class="cur-muted-note">${esc(s.tableEndedBody)}</p>
        <button type="button" class="cur-btn-amber" data-act="choose-host">${esc(s.openNewRoom)}</button>
        <button type="button" class="cur-btn-amber-sec" data-act="go-library">${esc(s.leaveBtn)}</button>
      </div>
    </div>`;
  }

  function renderCurrentSettings() {
    const s = t();
    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-settings-stack">
        <span class="cur-eyebrow cur-eyebrow-amber">${esc(s.appName)}</span>
        <h2 class="cur-leg-h1">${esc(s.settingsTitle)}</h2>
        <p class="cur-muted-note">${esc(s.settingsSubtitle)}</p>
        ${state.settingsSaveError ? `<div class="cur-banner-err" role="alert">${esc(s.settingsSaveFailed)}</div>` : ''}

        <div class="cur-leg-card">
          <span class="cur-eyebrow">${esc(s.languageLabel)}</span>
          <p class="cur-muted-note">${esc(s.languageHelp)}</p>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsLang === 'system'}" data-act="set-lang-opt" data-val="system">
            <span>${esc(s.langSystemFull)}</span><span class="cur-radio-dot"></span>
          </button>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsLang === 'en'}" data-act="set-lang-opt" data-val="en">
            <span>English</span><span class="cur-radio-dot"></span>
          </button>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsLang === 'ar'}" data-act="set-lang-opt" data-val="ar">
            <span>العربية</span><span class="cur-radio-dot"></span>
          </button>
        </div>

        <div class="cur-leg-card">
          <span class="cur-eyebrow">${esc(s.appearanceLabel)}</span>
          <p class="cur-muted-note">${esc(s.appearanceHelp)}</p>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsApp === 'system'}" data-act="set-app-opt" data-val="system">
            <span>${esc(s.appSystem)}</span><span class="cur-radio-dot"></span>
          </button>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsApp === 'light'}" data-act="set-app-opt" data-val="light">
            <span>${esc(s.appLight)}</span><span class="cur-radio-dot"></span>
          </button>
          <button type="button" class="cur-radio-row" role="radio" aria-checked="${state.settingsApp === 'dark'}" data-act="set-app-opt" data-val="dark">
            <span>${esc(s.appDark)}</span><span class="cur-radio-dot"></span>
          </button>
        </div>

        <div class="cur-leg-card">
          <span class="cur-eyebrow">${esc(s.a11yLabel)}</span>
          <p class="cur-muted-note">${esc(s.a11yHelp)}</p>
          <div class="pro-switch-row">
            <div>
              <strong class="cur-rec-title">${esc(s.reducedMotionTitle)}</strong>
              <span class="cur-rec-meta">${esc(s.reducedMotionDesc)}</span>
            </div>
            <button type="button" class="pro-switch" role="switch" aria-checked="${state.reducedMotion}" aria-label="${esc(s.reducedMotionTitle)}" data-act="toggle-motion">
              <span class="pro-switch-knob"></span>
            </button>
          </div>
        </div>
      </div>
    </div>
    ${renderCurrentBottomBar('settings')}`;
  }

  // Honest Current comparison state when viewing Proposed-only Profile route
  function renderCurrentProfileAbsent() {
    const s = t();
    return `<div class="app-scroll cur-surface-leg">
      <div class="cur-not-present-wrap">
        <div class="cur-not-present-card">
          <span class="cur-eyebrow cur-eyebrow-amber">${esc(s.curNotPresentEyebrow)}</span>
          <h2 class="cur-leg-h1">${esc(s.curNotPresentTitle)}</h2>
          <p class="cur-muted-note">${esc(s.curNotPresentBody)}</p>
          <ul class="cur-not-present-list">
            <li>${esc(s.curNotPresentB1)}</li>
            <li>${esc(s.curNotPresentB2)}</li>
            <li>${esc(s.curNotPresentB3)}</li>
          </ul>
          <div class="cur-not-present-actions">
            <button type="button" class="cur-btn-amber" data-act="go-name-entry">${esc(s.curJumpName)}</button>
            <button type="button" class="cur-btn-amber-sec" data-act="nav-settings">${esc(s.curJumpSettings)}</button>
          </div>
        </div>
      </div>
    </div>
    ${renderCurrentBottomBar('games')}`;
  }
  // =========================================================================
  // PROPOSED REDESIGN RENDERER (v3 Obsidian Charcoal + Illuminated Amber)
  // =========================================================================

  function renderProposedBottomBar(activeTab) {
    const s = t();
    const hasProfile = Boolean(profileStore.profile);
    return `<div class="pro-bottom-dock">
      <nav class="pro-bottom-bar" role="tablist" aria-label="Navigation">
        <button type="button" class="pro-tab-btn" role="tab" aria-selected="${activeTab === 'games'}" data-act="nav-games">
          ${ICONS.games}
          <span>${esc(s.gamesTab)}</span>
        </button>
        <button type="button" class="pro-tab-btn" role="tab" aria-selected="${activeTab === 'profile'}" data-act="nav-profile">
          ${ICONS.profile}
          ${hasProfile ? '<span class="pro-tab-badge-dot" aria-hidden="true"></span>' : ''}
          <span>${esc(s.profileTab)}</span>
        </button>
        <button type="button" class="pro-tab-btn" role="tab" aria-selected="${activeTab === 'settings'}" data-act="nav-settings">
          ${ICONS.settings}
          <span>${esc(s.settingsTab)}</span>
        </button>
      </nav>
    </div>`;
  }

  function renderProposedSeatChip(mode) {
    const s = t();
    const prof = profileStore.profile;
    const activeName = state.playerName.trim() || (prof ? prof.displayName : '');
    if (mode === 'saved-preview') {
      if (!prof) return '';
      return `<div class="pro-seat-chip">
        <div class="pro-seat-chip-left">
          ${renderAvatarEmblem(prof.avatarId, 'av-sz-sm')}
          <div class="pro-seat-chip-copy">
            <span class="pro-seat-chip-kicker">${esc(s.savedSeatKicker)}</span>
            <span class="pro-seat-chip-name">${esc(prof.displayName)}</span>
          </div>
        </div>
        <button type="button" class="pro-link-btn" data-act="nav-profile">${esc(s.editProfileBtn)}</button>
      </div>`;
    }
    const avatarHtml = prof
      ? renderAvatarEmblem(prof.avatarId, 'av-sz-sm')
      : `<span class="pro-avatar pro-avatar-soft">${esc((activeName || 'G').charAt(0).toUpperCase())}</span>`;
    return `<div class="pro-seat-chip">
      <div class="pro-seat-chip-left">
        ${avatarHtml}
        <div class="pro-seat-chip-copy">
          <span class="pro-seat-chip-kicker">${esc(s.activeSeatKicker)}</span>
          <span class="pro-seat-chip-name">${esc(activeName || s.guestName)}</span>
        </div>
      </div>
      <button type="button" class="pro-link-btn" data-act="change-seat-name">${esc(s.changeNameBtn)}</button>
    </div>`;
  }

  function renderCodeSlotsHtml(code) {
    let html = '';
    for (let i = 0; i < 6; i++) {
      if (i === 3) html += '<span class="pro-code-dash" aria-hidden="true">&middot;</span>';
      const ch = code[i] || '';
      const cls = ch
        ? 'pro-code-slot pro-code-slot-filled'
        : i === code.length ? 'pro-code-slot pro-code-slot-next' : 'pro-code-slot';
      html += `<span class="${cls}">${esc(ch)}</span>`;
    }
    return html;
  }

  function renderProposedHome(forceRecovery) {
    const s = t();
    const prof = profileStore.profile;
    const greetName = prof ? prof.displayName : s.guestName;
    const showRecovery = forceRecovery || state.homeShowSaved;
    const fg = featuredGameObj();
    const fgIdx = GAMES.findIndex((g) => g.id === fg.id);
    const localCount = GAMES.filter((g) => g.supportsLocal).length;
    const filtered = state.filter === 'empty'
      ? []
      : GAMES.filter((g) => state.filter === 'all' || (state.filter === 'local' ? g.supportsLocal : g.supportsLan));

    let recoveryHtml = '';
    if (state.homeRecoveryLoading) {
      recoveryHtml = `<div class="pro-loading-shimmer"><span class="pro-mini-spin" aria-hidden="true"></span><span>${esc(s.recoveryChecking)}</span></div>`;
    } else if (state.homeRecoveryUnavailable) {
      recoveryHtml = `<div class="pro-card pro-card-amber">
        <div class="pro-h2">${esc(s.recoveryUnavailTitle)}</div>
        <p class="pro-lead">${esc(s.recoveryUnavailBody)}</p>
        <div class="pro-editor-actions">
          <button type="button" class="pro-btn pro-btn-primary pro-btn-sm" data-act="retry-recovery">${esc(s.checkAgain)}</button>
        </div>
      </div>`;
    } else if (showRecovery && (state.savedLocal || state.savedMp)) {
      recoveryHtml = `<section class="pro-rec-drawer" aria-label="${esc(s.continueEyebrow)}">
        <div class="pro-rec-head">
          <span class="pro-rec-kicker"><span class="pro-rec-dot" aria-hidden="true"></span>${esc(s.continueEyebrow)}</span>
          <span class="pro-pill-count">${esc(s.savedOnDevice)}</span>
        </div>
        ${state.savedLocal ? `<div class="pro-rec-item">
          ${renderProposedCover('whodunit', 'pro-rec-thumb')}
          <button type="button" class="pro-rec-info" data-act="open-resume-failure">
            <span class="pro-rec-name">${esc(s.resumeGame(GAMES[0].title[state.locale]))}</span>
            <span class="pro-rec-badge-row"><span class="pro-mini-tag">${esc(s.onThisPhone)}</span></span>
          </button>
          <button type="button" class="pro-icon-trash" data-act="open-delete-local" aria-label="${esc(s.remove)}">${ICONS.trash}</button>
        </div>` : ''}
        ${state.savedMp ? `<div class="pro-rec-item">
          ${renderProposedCover('egyptian-dominoes', 'pro-rec-thumb')}
          <button type="button" class="pro-rec-info" data-act="open-reconnecting">
            <span class="pro-rec-name">${esc(s.rejoinMp)}</span>
            <span class="pro-rec-badge-row"><span class="pro-mini-tag pro-mini-tag-amber">${esc(s.rejoinSub)}</span></span>
          </button>
          <button type="button" class="pro-icon-trash" data-act="open-delete-mp" aria-label="${esc(s.remove)}">${ICONS.trash}</button>
        </div>` : ''}
      </section>`;
    }

    const featuredHeroHtml = `<section class="pro-hero-stage" aria-label="${esc(s.featuredTop)} ${esc(s.featuredAccent)}">
      <div class="pro-hero-visual pro-cover-bg-${fg.id}">
        <img class="pro-hero-visual-img" src="${PROPOSED_COVERS[fg.id]}" alt="">
        <div class="pro-hero-scrim">
          <div class="pro-hero-top">
            <div class="pro-stacked-head">
              <span class="pro-stacked-top">${esc(s.featuredTop)}</span>
              <span class="pro-stacked-accent">${esc(s.featuredAccent)}</span>
            </div>
            <span class="pro-hero-badge">${esc(fg.genre[state.locale])} &middot; ${esc(formatPlayerRange(fg))}</span>
          </div>
          <div class="pro-hero-copy">
            <h2 class="pro-hero-title">${esc(fg.title[state.locale])}</h2>
            <p class="pro-hero-tag">${esc(fg.tagline[state.locale])}</p>
          </div>
        </div>
      </div>
      <div class="pro-hero-deck">
        <div class="pro-hero-thumbs" role="group" aria-label="${esc(s.featuredTop)}">
          ${GAMES.map((g) => `<button type="button" class="pro-hero-thumb pro-cover-bg-${g.id}" data-act="select-featured" data-game="${g.id}" aria-pressed="${g.id === fg.id}" aria-label="${esc(g.title[state.locale])}">
            <img src="${PROPOSED_COVERS[g.id]}" alt="">
          </button>`).join('')}
        </div>
        <div class="pro-hero-ind" aria-hidden="true">
          ${GAMES.map((g, i) => `<span class="pro-hero-ind-seg ${i === fgIdx ? 'pro-hero-ind-seg-active' : ''}"></span>`).join('')}
        </div>
        <div class="pro-hero-transport">
          <button type="button" class="pro-transport-btn" data-act="featured-prev" aria-label="${esc(s.prevGameAria)}">${ICONS.chevronPrev}</button>
          <button type="button" class="pro-play-orb" data-act="play-featured">
            ${ICONS.play}
            <span>${esc(s.playGameCta(fg.title[state.locale]))}</span>
          </button>
          <button type="button" class="pro-transport-btn" data-act="featured-next" aria-label="${esc(s.nextGameAria)}">${ICONS.chevron}</button>
        </div>
      </div>
    </section>`;

    const listHtml = filtered.length === 0
      ? `<div class="pro-card pro-empty-box">
          <h3 class="pro-h2">${esc(s.emptyTitle)}</h3>
          <p class="pro-lead">${esc(s.emptyBody)}</p>
          <button type="button" class="pro-btn pro-btn-primary pro-btn-sm" data-act="set-filter" data-filter="all">${esc(s.showAllGames)}</button>
        </div>`
      : `<div class="pro-game-list">${filtered.map((g) => `<button type="button" class="pro-game-row" data-act="select-game" data-game="${g.id}">
          ${renderProposedCover(g.id, 'pro-row-thumb')}
          <span class="pro-row-copy">
            <span class="pro-row-title">${esc(g.title[state.locale])}</span>
            <span class="pro-row-meta">${esc(g.genre[state.locale])} &middot; ${esc(formatPlayerRange(g))}</span>
            <span class="pro-row-status">
              <span class="${g.supportsLocal ? 'pro-status-dot-green' : 'pro-status-dot-amber'}" aria-hidden="true"></span>
              <span>${esc(g.supportsLocal ? s.pillBoth : s.pillLan)}</span>
            </span>
          </span>
          <span class="pro-row-arrow" aria-hidden="true">${ICONS.arrowUpRight}</span>
        </button>`).join('')}</div>`;

    const avatarControl = prof
      ? renderAvatarEmblem(prof.avatarId, 'av-sz-sm')
      : ICONS.profile;

    return `<header class="pro-home-head">
      <div class="pro-greet-block">
        <div class="pro-greet-title">${esc(s.helloPrefix)} <span class="pro-accent-word">${esc(greetName)}</span></div>
        <span class="pro-greet-sub">${esc(s.homeSubtitle)}</span>
      </div>
      <div class="pro-head-actions">
        <button type="button" class="pro-circle-btn" data-act="quick-join" aria-label="${esc(s.quickJoinAria)}">${ICONS.keypad}</button>
        <button type="button" class="pro-avatar-btn ${prof ? 'pro-avatar-btn-saved' : ''}" data-act="nav-profile" aria-label="${esc(s.openProfileAria)}">
          ${avatarControl}
        </button>
      </div>
    </header>
    <div class="app-scroll">
      <div class="pro-pad-dock">
        ${recoveryHtml}
        ${featuredHeroHtml}
        <div class="pro-section-head">
          <div class="pro-stacked-head">
            <span class="pro-stacked-top">${esc(s.catalogTop)}</span>
            <span class="pro-stacked-accent">${esc(s.catalogAccent)}</span>
          </div>
          <span class="pro-pill-count">${esc(s.gamesCount(filtered.length))}</span>
        </div>
        <div class="pro-filter-row" role="group" aria-label="Catalog filter">
          <button type="button" class="pro-filter-chip" data-act="set-filter" data-filter="all" aria-pressed="${state.filter === 'all'}">${esc(s.filterAll)} <span class="pro-chip-num">${GAMES.length}</span></button>
          <button type="button" class="pro-filter-chip" data-act="set-filter" data-filter="local" aria-pressed="${state.filter === 'local'}">${esc(s.filterLocal)} <span class="pro-chip-num">${localCount}</span></button>
          <button type="button" class="pro-filter-chip" data-act="set-filter" data-filter="nearby" aria-pressed="${state.filter === 'nearby'}">${esc(s.filterNearby)} <span class="pro-chip-num">${GAMES.length}</span></button>
        </div>
        ${listHtml}
        <button type="button" class="pro-lan-banner" data-act="quick-join">
          <span>
            <span class="pro-lan-banner-kicker">${esc(s.quickJoinKicker)}</span>
            <span class="pro-lan-banner-title">${esc(s.quickJoinTitle)}</span>
            <span class="pro-lan-banner-sub">${esc(s.quickJoinSub)}</span>
          </span>
          <span class="pro-lan-banner-icon" aria-hidden="true">${ICONS.keypad}</span>
        </button>
      </div>
    </div>
    ${renderProposedBottomBar('games')}`;
  }

  function renderProposedModePicker() {
    const s = t();
    const g = currentGame();
    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="go-library" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(s.setupEyebrow)}</div>
        <div class="pro-h2">${esc(g.title[state.locale])}</div>
      </div>
      <span class="pro-pill-count">${esc(formatPlayerRange(g))}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        <div class="pro-game-hero">
          ${renderProposedCover(g.id, 'pro-hero-art-sq')}
          <div class="pro-flow-title-wrap">
            <h2 class="pro-h1">${esc(g.title[state.locale])}</h2>
            <p class="pro-lead">${esc(g.tagline[state.locale])}</p>
            <div class="pro-hero-meta">
              <span class="pro-meta-chip">${esc(g.genre[state.locale])}</span>
              <span class="pro-meta-chip">${esc(g.supportsLocal ? s.pillBoth : s.pillLan)}</span>
            </div>
          </div>
        </div>

        ${renderProposedSeatChip('saved-preview')}

        ${g.supportsLocal ? `
          <div class="pro-section-label">
            <span>${esc(s.onePhone)}</span>
            <span>${esc(s.soloUnavailable)}</span>
          </div>
          <button type="button" class="pro-mode-tile pro-mode-tile-primary" data-act="choose-pass-and-play">
            <span class="pro-mode-icon">${ICONS.pass}</span>
            <span class="pro-mode-copy">
              <span class="pro-mode-title">${esc(s.passAndPlay)}</span>
              <span class="pro-mode-desc">${esc(s.passAndPlayBody)}</span>
            </span>
            <span class="pro-chevron" aria-hidden="true">${ICONS.chevron}</span>
          </button>
        ` : ''}

        <div class="pro-section-label"><span>${esc(s.nearbyPhones)}</span></div>
        <div class="pro-info-strip">${ICONS.wifi}<span>${esc(s.lanNote)}</span></div>

        <button type="button" class="pro-mode-tile ${!g.supportsLocal ? 'pro-mode-tile-primary' : ''}" data-act="choose-host">
          <span class="pro-mode-icon">${ICONS.host}</span>
          <span class="pro-mode-copy">
            <span class="pro-mode-title">${esc(s.hostTitle)}</span>
            <span class="pro-mode-desc">${esc(s.hostBody)}</span>
          </span>
          <span class="pro-chevron" aria-hidden="true">${ICONS.chevron}</span>
        </button>

        <button type="button" class="pro-mode-tile" data-act="choose-join">
          <span class="pro-mode-icon">${ICONS.join}</span>
          <span class="pro-mode-copy">
            <span class="pro-mode-title">${esc(s.joinTitle)}</span>
            <span class="pro-mode-desc">${esc(s.joinBody)}</span>
          </span>
          <span class="pro-chevron" aria-hidden="true">${ICONS.chevron}</span>
        </button>

        <p class="pro-steps-mini">${esc(s.nearbyFlowHint)}</p>
      </div>
    </div>`;
  }

  function renderProposedPermission() {
    const s = t();
    const g = currentGame();
    const hasSaved = Boolean(profileStore.profile);
    const totalSteps = state.role === 'host' ? (hasSaved ? 2 : 3) : (hasSaved ? 3 : 4);
    const ey = state.permissionState === 'blocked'
      ? s.permBlockedEyebrow
      : state.permissionState === 'unclassified' ? s.permDeniedEyebrow : s.permEyebrow;
    const body = state.permissionState === 'blocked'
      ? s.permBlockedBody
      : state.permissionState === 'unclassified' ? s.permDeniedBody : s.permBody;
    const isErr = state.permissionState !== 'ready';
    const statusPill = state.permissionState === 'blocked'
      ? `<span class="pro-danger-pill">${ICONS.lock} ${esc(s.permBlockedEyebrow)}</span>`
      : state.permissionState === 'unclassified'
        ? `<span class="pro-warn-pill">${ICONS.wifi} ${esc(s.permDeniedEyebrow)}</span>`
        : `<span class="pro-privacy-pill">${ICONS.shield} ${esc(s.noLocationBadge)}</span>`;

    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="go-mode-picker" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(g.title[state.locale])}</div>
        <div class="pro-h2">${esc(state.role === 'host' ? s.hostTitle : s.joinTitle)}</div>
      </div>
      <span class="pro-step-pill">${esc(s.stepOf(1, totalSteps))}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        ${renderProposedSeatChip('saved-preview')}
        <div class="pro-card ${isErr ? 'pro-card-amber' : ''}">
          <span class="pro-eyebrow">${esc(ey)}</span>
          <h2 class="pro-h1">${esc(s.permTitle)}</h2>
          <p class="pro-lead">${esc(body)}</p>
          ${statusPill}
        </div>
      </div>
    </div>
    <div class="pro-sticky-bar">
      ${isErr
        ? `<button type="button" class="pro-btn pro-btn-primary" data-act="sim-open-settings">${esc(s.openAppSettings)}</button>
           <button type="button" class="pro-btn pro-btn-secondary" data-act="perm-continue">${esc(s.continueBtn)}</button>`
        : `<button type="button" class="pro-btn pro-btn-primary" data-act="perm-continue">${esc(s.continueBtn)}</button>`}
      <button type="button" class="pro-btn pro-btn-secondary" data-act="go-mode-picker">${esc(s.backBtn)}</button>
    </div>`;
  }

  function renderProposedNameEntry() {
    const s = t();
    const g = currentGame();
    const isHost = state.role === 'host';
    const valid = isValidName(state.playerName);
    const prof = profileStore.profile;
    const preview = state.playerName.trim() || (state.locale === 'ar' ? 'اسمك هنا' : 'Your seat name');
    const initial = preview.charAt(0).toUpperCase();
    const saveTitle = prof ? s.updateProfileTitle : s.saveToProfileTitle;
    const saveSub = prof ? s.updateProfileSub : s.saveToProfileSub;

    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="go-permission" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(g.title[state.locale])}</div>
        <div class="pro-h2">${esc(isHost ? s.hostTitle : s.joinTitle)}</div>
      </div>
      <span class="pro-step-pill">${esc(s.stepOf(2, isHost ? 3 : 4))}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        <h2 class="pro-h1">${esc(isHost ? s.nameTitleHost : s.nameTitlePeer)}</h2>
        <p class="pro-lead">${esc(s.nameHelpPro)}</p>

        <label class="pro-field-label" for="pro-name-input">
          <span>${esc(s.nameField)}</span>
          <span class="pro-field-counter" data-name-count="1">${state.playerName.length}/20</span>
        </label>
        <input id="pro-name-input" class="pro-input" type="text" maxlength="20" autocomplete="off"
          placeholder="${esc(s.namePlaceholder)}" value="${esc(state.playerName)}" data-input="name">

        <div class="pro-seat-preview">
          ${prof ? renderAvatarEmblem(prof.avatarId, 'av-sz-sm') : `<span class="pro-avatar" data-name-avatar="1">${esc(initial)}</span>`}
          <div class="pro-flow-title-wrap">
            <div class="pro-eyebrow">${esc(s.seatPreviewLabel)}</div>
            <div class="pro-row-title" data-name-preview="1">${esc(preview)}</div>
          </div>
          ${prof && state.playerName.trim() === prof.displayName ? `<span class="pro-mini-tag pro-mini-tag-amber">${esc(s.profileTab)}</span>` : ''}
        </div>

        <div class="pro-save-opt">
          <div class="pro-save-opt-copy">
            <span class="pro-save-opt-title">${esc(saveTitle)}</span>
            <span class="pro-save-opt-sub">${esc(saveSub)}</span>
          </div>
          <button type="button" class="pro-switch" role="switch" aria-checked="${state.saveNameToProfile}" aria-label="${esc(saveTitle)}" data-act="toggle-save-name-profile">
            <span class="pro-switch-knob"></span>
          </button>
        </div>
      </div>
    </div>
    <div class="pro-sticky-bar">
      <button type="button" class="pro-btn pro-btn-primary" data-act="submit-name" data-submit-name="1" ${valid ? '' : 'disabled'}>${esc(isHost ? s.continueToTable : s.continueToCode)}</button>
    </div>
    ${renderSimulatedKeyboard()}`;
  }

  function renderProposedRoomCode() {
    const s = t();
    const g = currentGame();
    const valid = isValidRoomCode(state.roomCode);
    const backAct = state.skippedNameEntry ? 'go-permission' : 'go-name-entry';
    const stepText = state.skippedNameEntry ? s.stepOf(2, 3) : s.stepOf(3, 4);

    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="${backAct}" aria-label="${esc(s.backBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(g.title[state.locale])}</div>
        <div class="pro-h2">${esc(s.joinTitle)}</div>
      </div>
      <span class="pro-step-pill">${esc(stepText)}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        ${renderProposedSeatChip('active')}
        <div class="pro-card">
          <h2 class="pro-h1">${esc(s.joinCodeField)}</h2>
          <p class="pro-lead">${esc(s.joinCodeHelp)} ${esc(s.joinCodeApproval)}</p>
          <div class="pro-code-slots" data-code-slots="1" aria-hidden="true">
            ${renderCodeSlotsHtml(state.roomCode)}
          </div>
          <label class="pro-field-label" for="pro-code-input">
            <span>${esc(s.codeAlphabetHint)}</span>
            <span class="pro-field-counter mono-ltr" data-code-count="1">${state.roomCode.length}/6</span>
          </label>
          <input id="pro-code-input" class="pro-input mono-ltr" type="text" maxlength="6" autocomplete="off"
            placeholder="WX2Y3Z" value="${esc(state.roomCode)}" data-input="code">
          ${state.codeError ? `<div class="pro-banner-err" role="alert">${esc(s.roomIncompatible)}</div>` : ''}
        </div>
      </div>
    </div>
    <div class="pro-sticky-bar">
      <button type="button" class="pro-btn pro-btn-primary" data-act="submit-code" data-submit-code="1" ${valid ? '' : 'disabled'}>
        ${esc(valid ? s.findRoom : s.codeNeededHint(state.roomCode.length))}
      </button>
    </div>
    ${renderSimulatedKeyboard()}`;
  }

  function renderProposedWaiting() {
    const s = t();
    const g = currentGame();
    const isErr = state.waitingState === 'connection-error';
    const isFinding = state.waitingState === 'peer-finding' || state.waitingState === 'host-opening';
    const title = state.waitingState === 'host-opening'
      ? s.openingTable
      : state.waitingState === 'peer-finding'
        ? s.connectingRoom
        : isErr ? s.roomErrorTitle : s.waitHostTitle;

    const steps = isFinding
      ? [
          { state: 'active', label: s.findingStep1 },
          { state: 'idle', label: s.findingStep2 },
          { state: 'idle', label: s.findingStep3 }
        ]
      : [
          { state: 'done', label: s.waitStep1 },
          { state: 'done', label: s.waitStep2 },
          { state: 'active', label: s.waitStep3 }
        ];

    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="open-exit-modal" aria-label="${esc(s.leaveBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(g.title[state.locale])}</div>
        <div class="pro-h2">${esc(s.hostedBy(hostDisplayName()))}</div>
      </div>
      <span class="pro-step-pill mono-ltr">${esc(state.lobbyCode)}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        <div class="pro-game-hero">
          ${renderProposedCover(g.id, 'pro-hero-art-sq')}
          <div class="pro-flow-title-wrap">
            <h2 class="pro-h1">${esc(title)}</h2>
            <p class="pro-lead">${esc(isErr ? s.roomErrorBody : s.hostedBy(hostDisplayName()))}</p>
          </div>
        </div>
        ${!isErr ? `<div class="pro-card">
          <div class="pro-wait-steps">
            ${steps.map((st, idx) => `<div class="pro-wait-step ${st.state === 'done' ? 'pro-wait-step-done' : st.state === 'active' ? 'pro-wait-step-active' : ''}">
              <span class="pro-wait-bullet">${st.state === 'done' ? '&#10003;' : idx + 1}</span>
              <span>${esc(st.label)}</span>
            </div>`).join('')}
          </div>
        </div>` : `<div class="pro-card pro-card-amber">
          <span class="pro-danger-pill">${ICONS.wifi} ${esc(s.roomErrorTitle)}</span>
          <p class="pro-lead">${esc(s.roomErrorBody)}</p>
        </div>`}
      </div>
    </div>
    <div class="pro-sticky-bar">
      ${isErr ? `<button type="button" class="pro-btn pro-btn-primary" data-act="retry-waiting">${esc(s.tryAgain)}</button>` : ''}
      <button type="button" class="pro-btn pro-btn-secondary" data-act="open-exit-modal">${esc(s.leaveBtn)}</button>
    </div>`;
  }

  function renderProposedLobby() {
    const s = t();
    const g = currentGame();
    const prof = profileStore.profile;
    const count = state.lobbyConnected.length + 1;
    const inRange = count >= g.minPlayers && count <= g.maxPlayers;
    const canStart = state.lobbyPending.length === 0 && inRange;
    const startHint = state.lobbyPending.length > 0
      ? s.waitForAdmission
      : !inRange ? s.waitForPlayers(formatPlayerRange(g)) : s.readyToStart;
    const groupedCode = `${state.lobbyCode.slice(0, 3)} \u00B7 ${state.lobbyCode.slice(3)}`;
    const hostName = hostDisplayName();

    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="open-exit-modal" aria-label="${esc(s.leaveBtn)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap">
        <div class="pro-eyebrow">${esc(s.lobbyWelcome)}</div>
        <div class="pro-h2">${esc(g.title[state.locale])}</div>
      </div>
      <span class="pro-pill-count">${esc(formatPlayerRange(g))}</span>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        <div class="pro-pass-card">
          <div class="pro-pass-top">
            <div class="pro-pass-brand">
              ${renderProposedCover(g.id, 'pro-lobby-thumb')}
              <div class="pro-pass-titles">
                <div class="pro-eyebrow">${esc(s.roomCodeLabel)}</div>
                <div class="pro-h2">${esc(s.sameWifiLabel)}</div>
              </div>
            </div>
          </div>
          <div class="pro-code-banner">
            <span class="pro-code-big mono-ltr">${esc(groupedCode)}</span>
            <button type="button" class="pro-copy-btn" data-act="copy-code">${esc(s.copyCode)}</button>
          </div>
        </div>

        ${renderProposedSeatChip('active')}

        ${state.lobbyPending.length > 0 ? `<div class="pro-section-label">
          <span>${esc(s.joinRequestsHeading)}</span>
          <span class="pro-mini-tag pro-mini-tag-amber">${state.lobbyPending.length}</span>
        </div>
        ${state.lobbyPending.map((req) => `<div class="pro-req-card">
          <div class="pro-req-head">
            <span class="pro-avatar pro-avatar-soft">${esc(req[state.locale].charAt(0).toUpperCase())}</span>
            <strong>${esc(s.wantsToJoin(req[state.locale]))}</strong>
          </div>
          <div class="pro-req-actions">
            <button type="button" class="pro-btn pro-btn-primary pro-btn-sm" data-act="approve-req" data-req="${req.id}">${esc(s.approveShort)}</button>
            <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="decline-req" data-req="${req.id}">${esc(s.declineShort)}</button>
          </div>
        </div>`).join('')}` : ''}

        <div class="pro-card">
          <div class="pro-pass-top">
            <h3 class="pro-h2">${esc(s.playersCount(count))}</h3>
            <span class="pro-pill-count">${count} / ${g.maxPlayers}</span>
          </div>
          <progress class="pro-seat-progress" value="${Math.min(count, g.maxPlayers)}" max="${g.maxPlayers}"></progress>
          <div class="pro-roster-row">
            ${prof ? renderAvatarEmblem(prof.avatarId, 'av-sz-sm') : `<span class="pro-avatar">${esc(hostName.charAt(0).toUpperCase())}</span>`}
            <strong class="pro-flow-title-wrap">${esc(hostName)}</strong>
            <span class="pro-mini-tag pro-mini-tag-amber">${esc(s.hostYou)}</span>
          </div>
          ${state.lobbyConnected.map((p) => `<div class="pro-roster-row">
            <span class="pro-avatar pro-avatar-soft">${esc(p[state.locale].charAt(0).toUpperCase())}</span>
            <span class="pro-flow-title-wrap">${esc(p[state.locale])}</span>
            <span class="pro-status-dot" aria-hidden="true"></span>
            <span class="pro-row-meta">${esc(s.connected)}</span>
          </div>`).join('')}
          ${state.lobbyConnected.length === 0 ? `<p class="pro-lead">${esc(s.waitingPlayers)}</p>` : ''}
        </div>

        <div class="pro-card">
          <h3 class="pro-h2">${esc(s.makeItYourGame)}</h3>
          <div class="pro-setup-chips" role="radiogroup" aria-label="${esc(s.makeItYourGame)}">
            ${g.preset[state.locale].map((label, idx) => `<button type="button" class="pro-setup-chip" role="radio" aria-checked="${state.lobbyPreset === idx}" aria-pressed="${state.lobbyPreset === idx}" data-act="set-preset" data-preset="${idx}">${esc(label)}</button>`).join('')}
          </div>
        </div>
      </div>
    </div>
    <div class="pro-sticky-bar">
      <div class="pro-steps-mini">${esc(startHint)}</div>
      <button type="button" class="pro-btn pro-btn-primary" data-act="start-table" ${canStart ? '' : 'disabled'}>${esc(s.startWith(count))}</button>
      <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="open-exit-modal">${esc(s.leaveBtn)}</button>
    </div>`;
  }

  function renderProposedRecovery() {
    const s = t();
    if (state.recoverySub === 'home' || state.recoverySub === 'delete-local' || state.recoverySub === 'delete-mp') {
      return renderProposedHome(true);
    }
    if (state.recoverySub === 'failure') {
      return `<header class="pro-flow-head">
        <button type="button" class="pro-back-btn" data-act="go-library" aria-label="${esc(s.backToGames)}">${ICONS.back}</button>
        <div class="pro-flow-title-wrap">
          <div class="pro-eyebrow">${esc(s.resumeFailEyebrow)}</div>
          <div class="pro-h2">${esc(s.appName)}</div>
        </div>
      </header>
      <div class="app-scroll">
        <div class="pro-pad">
          <div class="pro-card pro-card-amber">
            <span class="pro-warn-pill">${esc(s.resumeFailEyebrow)}</span>
            <h2 class="pro-h1">${esc(s.resumeFailTitle)}</h2>
            <p class="pro-lead">${esc(s.resumeFailBody)}</p>
          </div>
        </div>
      </div>
      <div class="pro-sticky-bar">
        <button type="button" class="pro-btn pro-btn-primary" data-act="sim-retry-save">${esc(s.tryAgain)}</button>
        <button type="button" class="pro-btn pro-btn-secondary" data-act="go-library">${esc(s.backToGames)}</button>
        <button type="button" class="pro-btn pro-btn-danger-outline pro-btn-sm" data-act="open-delete-local">${esc(s.resumeFailDiscard)}</button>
      </div>`;
    }
    if (state.recoverySub === 'reconnecting') {
      return `<div class="pro-cover-screen">
        <div class="pro-cover-card">
          <div class="pro-pulse-ring" aria-hidden="true">${ICONS.lock}</div>
          <span class="pro-mini-tag pro-mini-tag-amber">${esc(s.privateCoverBadge)}</span>
          <h2 class="pro-h1">${esc(s.reconnectingTitle)}</h2>
          <p class="pro-lead">${esc(s.reconnectingBody)}</p>
          <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="go-library">${esc(s.leaveBtn)}</button>
        </div>
      </div>`;
    }
    return `<header class="pro-flow-head">
      <button type="button" class="pro-back-btn" data-act="go-library" aria-label="${esc(s.backToGames)}">${ICONS.back}</button>
      <div class="pro-flow-title-wrap"><div class="pro-eyebrow">${esc(s.appName)}</div></div>
    </header>
    <div class="app-scroll">
      <div class="pro-pad">
        <div class="pro-card">
          <h2 class="pro-h1">${esc(s.tableEndedTitle)}</h2>
          <p class="pro-lead">${esc(s.tableEndedBody)}</p>
        </div>
      </div>
    </div>
    <div class="pro-sticky-bar">
      <button type="button" class="pro-btn pro-btn-primary" data-act="choose-host">${esc(s.openNewRoom)}</button>
      <button type="button" class="pro-btn pro-btn-secondary" data-act="go-library">${esc(s.leaveBtn)}</button>
    </div>`;
  }

  function renderProposedSettings() {
    const s = t();
    const prof = profileStore.profile;
    return `<header class="pro-home-head">
      <div class="pro-greet-block">
        <div class="pro-greet-title">${esc(s.settingsTitle)}</div>
        <span class="pro-greet-sub">${esc(s.settingsSubtitle)}</span>
      </div>
      <div class="pro-head-actions">
        <button type="button" class="pro-avatar-btn ${prof ? 'pro-avatar-btn-saved' : ''}" data-act="nav-profile" aria-label="${esc(s.openProfileAria)}">
          ${prof ? renderAvatarEmblem(prof.avatarId, 'av-sz-sm') : ICONS.profile}
        </button>
      </div>
    </header>
    <div class="app-scroll">
      <div class="pro-pad-dock">
        ${state.settingsSaveError ? `<div class="pro-banner-err" role="alert">${esc(s.settingsSaveFailed)}</div>` : ''}

        <div class="pro-card">
          <h3 class="pro-h2">${esc(s.languageLabel)}</h3>
          <p class="pro-lead">${esc(s.languageHelp)}</p>
          <div class="pro-seg-control" role="radiogroup" aria-label="${esc(s.languageLabel)}">
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsLang === 'system'}" data-act="set-lang-opt" data-val="system">${esc(s.langSystem)}</button>
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsLang === 'en'}" data-act="set-lang-opt" data-val="en">English</button>
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsLang === 'ar'}" data-act="set-lang-opt" data-val="ar">العربية</button>
          </div>
        </div>

        <div class="pro-card">
          <h3 class="pro-h2">${esc(s.appearanceLabel)}</h3>
          <p class="pro-lead">${esc(s.appearanceHelp)}</p>
          <div class="pro-seg-control" role="radiogroup" aria-label="${esc(s.appearanceLabel)}">
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsApp === 'system'}" data-act="set-app-opt" data-val="system">${esc(s.appSystem)}</button>
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsApp === 'light'}" data-act="set-app-opt" data-val="light">${esc(s.appLight)}</button>
            <button type="button" class="pro-seg-opt" role="radio" aria-checked="${state.settingsApp === 'dark'}" data-act="set-app-opt" data-val="dark">${esc(s.appDark)}</button>
          </div>
        </div>

        <div class="pro-card">
          <h3 class="pro-h2">${esc(s.a11yLabel)}</h3>
          <div class="pro-switch-row">
            <div>
              <strong class="pro-mode-title">${esc(s.reducedMotionTitle)}</strong>
              <div class="pro-mode-desc">${esc(s.reducedMotionDesc)}</div>
            </div>
            <button type="button" class="pro-switch" role="switch" aria-checked="${state.reducedMotion}" aria-label="${esc(s.reducedMotionTitle)}" data-act="toggle-motion">
              <span class="pro-switch-knob"></span>
            </button>
          </div>
        </div>
      </div>
    </div>
    ${renderProposedBottomBar('settings')}`;
  }

  function renderProposedProfile() {
    const s = t();
    const prof = profileStore.profile;
    const stats = computeProfileStats();
    const hasAnyLocalData = Boolean(prof) || stats.completed > 0;
    const draftValid = isValidName(state.profileDraftName);
    const activeAvatarId = prof ? prof.avatarId : state.profileDraftAvatar;

    const outcomeLabel = (o) => o === 'win' ? s.outcomeWin : o === 'loss' ? s.outcomeLoss : o === 'tie' ? s.outcomeTie : s.outcomeUnscored;
    const outcomeCls = (o) => o === 'win' ? 'out-win' : o === 'loss' ? 'out-loss' : o === 'tie' ? 'out-tie' : 'out-unscored';

    const editorHtml = state.profileEditing ? `<section class="pro-card pro-card-accent" aria-label="${esc(prof ? s.profileEditTitle : s.profileCreateTitle)}">
      <div class="pro-eyebrow">${esc(s.profileBadge)}</div>
      <h3 class="pro-h2">${esc(prof ? s.profileEditTitle : s.profileCreateTitle)}</h3>
      <label class="pro-field-label" for="pro-profile-name-input">
        <span>${esc(s.nameField)}</span>
        <span class="pro-field-counter" data-profile-name-count="1">${state.profileDraftName.length}/20</span>
      </label>
      <input id="pro-profile-name-input" class="pro-input" type="text" maxlength="20" autocomplete="off"
        placeholder="${esc(s.namePlaceholder)}" value="${esc(state.profileDraftName)}" data-input="profile-name">

      <div class="pro-field-label"><span>${esc(s.profileAvatarLabel)}</span></div>
      <div class="pro-avatar-grid" role="group" aria-label="${esc(s.profileAvatarLabel)}">
        ${AVATARS.map((av) => `<button type="button" class="pro-avatar-choice" data-act="select-avatar" data-avatar="${av.id}" aria-pressed="${state.profileDraftAvatar === av.id}">
          ${renderAvatarEmblem(av.id, 'av-sz-sm')}
          <span>${esc(av.label[state.locale])}</span>
        </button>`).join('')}
      </div>

      <p class="pro-demo-note">${esc(s.profilePrivacyNote)}</p>
      <div class="pro-editor-actions">
        <button type="button" class="pro-btn pro-btn-primary pro-btn-sm" data-act="save-profile" data-submit-profile="1" ${draftValid ? '' : 'disabled'}>${esc(s.profileSaveBtn)}</button>
        <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="cancel-profile-edit">${esc(prof ? s.profileCancelBtn : s.profileGuestBtn)}</button>
      </div>
    </section>` : '';

    const breakdownHtml = stats.breakdown.length > 0
      ? `<div class="pro-card">
          <div class="pro-pass-top">
            <h3 class="pro-h2">${esc(s.profileBreakdownTitle)}</h3>
            <span class="pro-pill-count">${stats.breakdown.length}/${GAMES.length}</span>
          </div>
          <div class="pro-breakdown-list">
            ${stats.breakdown.map((b) => {
              const g = GAMES.find((x) => x.id === b.gameId) || GAMES[0];
              const wlt = `${b.wins}W \u00B7 ${b.losses}L` + (b.ties ? ` \u00B7 ${b.ties}T` : '') + (b.unscored ? ` \u00B7 ${b.unscored}U` : '');
              return `<div class="pro-breakdown-row">
                ${renderProposedCover(g.id, 'pro-breakdown-thumb')}
                <div class="pro-breakdown-mid">
                  <div class="pro-breakdown-title-row">
                    <span class="pro-breakdown-name">${esc(g.title[state.locale])}</span>
                    <span class="pro-breakdown-wlt mono-ltr">${esc(wlt)}</span>
                  </div>
                  <progress class="pro-bar-progress" value="${b.pct}" max="100"></progress>
                </div>
                <span class="pro-breakdown-pct mono-ltr">${b.pct}%</span>
              </div>`;
            }).join('')}
          </div>
        </div>`
      : '';

    const historyHtml = stats.history.length > 0
      ? `<div class="pro-card">
          <div class="pro-pass-top">
            <h3 class="pro-h2">${esc(s.profileHistoryTitle)}</h3>
            <span class="pro-pill-count">${stats.history.length}</span>
          </div>
          <div class="pro-history-list">
            ${stats.history.slice(0, 8).map((entry) => {
              const g = GAMES.find((x) => x.id === entry.gameId) || GAMES[0];
              const modeTxt = entry.mode === 'pass-and-play' ? s.modePassTag : s.modeLanTag;
              return `<div class="pro-history-row">
                ${renderProposedCover(g.id, 'pro-breakdown-thumb')}
                <div class="pro-history-copy">
                  <span class="pro-history-title">${esc(g.title[state.locale])}</span>
                  <span class="pro-history-meta">${esc(modeTxt)} &middot; ${esc(formatPlaytime(entry.durationMin, state.locale))} &middot; ${esc(s.demoFixtureTag)}</span>
                </div>
                <span class="pro-outcome-pill ${outcomeCls(entry.outcome)}">${esc(outcomeLabel(entry.outcome))}</span>
              </div>`;
            }).join('')}
          </div>
        </div>`
      : '';

    return `<header class="pro-home-head">
      <div class="pro-greet-block">
        <div class="pro-greet-title">${esc(s.helloPrefix)} <span class="pro-accent-word">${esc(prof ? prof.displayName : s.guestName)}</span></div>
        <span class="pro-greet-sub">${esc(prof ? s.profileSubtitleSaved : s.profileSubtitleGuest)}</span>
      </div>
      <div class="pro-head-actions">
        <span class="pro-mini-tag pro-mini-tag-amber">${esc(s.profileBadge)}</span>
      </div>
    </header>
    <div class="app-scroll">
      <div class="pro-pad-dock">
        <div class="pro-profile-summary">
          ${renderAvatarEmblem(activeAvatarId, 'av-sz-lg')}
          <div class="pro-profile-summary-copy">
            <div class="pro-h2">${esc(prof ? prof.displayName : s.guestName)}</div>
            <div class="pro-row-meta">${esc(prof ? s.savedSeatKicker : s.profileSubtitleGuest)}</div>
          </div>
          ${!state.profileEditing ? `<button type="button" class="pro-link-btn" data-act="edit-profile">${ICONS.edit}<span>${esc(prof ? s.editProfileBtn : (state.locale === 'ar' ? 'إنشاء' : 'Create'))}</span></button>` : ''}
        </div>

        ${editorHtml}

        <section class="pro-stat-hero" aria-label="${esc(s.profilePlaytimeTitle)}">
          <div class="pro-stat-hero-top">
            <span class="pro-eyebrow">${esc(s.profilePlaytimeTitle)}</span>
            <span class="pro-mini-tag">${esc(s.profileBadge)}</span>
          </div>
          <div class="pro-stat-main">
            <div>
              <div class="pro-playtime-val" data-stat-playtime="1">${esc(formatPlaytime(stats.totalMinutes, state.locale))}</div>
              <div class="pro-playtime-sub">${esc(s.profilePlaytimeSub)}</div>
            </div>
            <div class="pro-stat-emblem" aria-hidden="true">${ICONS.clockTable}</div>
          </div>
          <div class="pro-stat-strip">
            <div class="pro-stat-cell">
              <span class="pro-stat-num" data-stat-completed="1">${stats.completed}</span>
              <span class="pro-stat-lbl">${esc(s.profileCompleted)}</span>
            </div>
            <div class="pro-stat-cell">
              <span class="pro-stat-num mono-ltr" data-stat-wl="1">${stats.wins}\u2013${stats.losses}</span>
              <span class="pro-stat-lbl">${esc(s.profileWinsLosses)}</span>
            </div>
            <div class="pro-stat-cell">
              <span class="pro-stat-num mono-ltr" data-stat-tu="1">${stats.ties} / ${stats.unscored}</span>
              <span class="pro-stat-lbl">${esc(s.profileTiesUnscored)}</span>
            </div>
          </div>
        </section>

        ${stats.completed === 0 ? `<div class="pro-empty-honest">
          <h3 class="pro-h2">${esc(s.profileEmptyTitle)}</h3>
          <p class="pro-lead">${esc(s.profileEmptyBody)}</p>
        </div>` : ''}

        ${breakdownHtml}
        ${historyHtml}

        <section class="pro-fixture-card" aria-label="${esc(s.profileFixtureTitle)}">
          <div class="pro-eyebrow">${esc(s.profileFixtureKicker)}</div>
          <h3 class="pro-h2">${esc(s.profileFixtureTitle)}</h3>
          <div class="pro-fixture-games" role="group" aria-label="Game for demo fixture">
            ${GAMES.map((g) => `<button type="button" class="pro-fx-game-pill" data-act="pick-fx-game" data-game="${g.id}" aria-pressed="${state.fixtureGameId === g.id}">${esc(g.title[state.locale])}</button>`).join('')}
          </div>
          <div class="pro-fixture-btns">
            <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="record-fixture" data-outcome="win">${esc(s.fixtureWin)}</button>
            <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="record-fixture" data-outcome="loss">${esc(s.fixtureLoss)}</button>
            <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="record-fixture" data-outcome="tie">${esc(s.fixtureTie)}</button>
            <button type="button" class="pro-btn pro-btn-secondary pro-btn-sm" data-act="record-fixture" data-outcome="unscored">${esc(s.fixtureUnscored)}</button>
          </div>
          <p class="pro-demo-note">${esc(s.profileFixtureNote)}</p>
        </section>

        ${hasAnyLocalData ? `<button type="button" class="pro-btn pro-btn-danger-outline pro-btn-sm" data-act="open-reset-profile">
          ${ICONS.trash}
          <span>${esc(s.resetProfileBtn)}</span>
        </button>` : ''}
      </div>
    </div>
    ${renderProposedBottomBar('profile')}`;
  }

  // =========================================================================
  // Top-Level Rendering & Chrome Updates
  // =========================================================================

  function renderCurrentViewport() {
    const shell = document.getElementById('device-shell-current');
    const vp = document.getElementById('viewport-current');
    const foot = document.getElementById('current-footnote');
    const cap = resolveCapture();

    if (state.currentView === 'capture' && cap) {
      shell.dataset.sb = 'capture';
      vp.innerHTML = `<div class="capture-view">
        <div class="capture-bar">
          <span class="capture-meta">${esc(cap.platform)} &middot; ${esc(cap.device)} &middot; ${esc(cap.px)}</span>
          <a class="capture-open-link" href="${esc(cap.src)}" target="_blank" rel="noopener">Full PNG &#8599;</a>
        </div>
        <div class="capture-img-wrap">
          <img class="capture-img" src="${esc(cap.src)}" alt="Current Parlor ${esc(state.screen)} screenshot from ${esc(cap.platform)}">
        </div>
      </div>`;
      const img = vp.querySelector('img');
      if (img) {
        img.addEventListener('error', () => {
          const wrap = vp.querySelector('.capture-img-wrap');
          if (wrap) {
            wrap.innerHTML = `<div class="capture-fallback">
              <p>Capture image is served on the gallery host at:</p>
              <code>${esc(cap.src)}</code>
              <button type="button" class="wb-fx-btn" data-current-view="interactive">Switch back to Interactive Current</button>
            </div>`;
          }
        });
      }
      foot.textContent = cap.exactMatch
        ? `Exact capture matched (${cap.platform}, ${cap.profile}, ${state.locale.toUpperCase()}, ${state.theme}).`
        : `Closest available capture (${cap.platform}, ${cap.profile}); switch to Interactive to test this exact viewport/theme/locale.`;
      return;
    }

    const usesLibSurface = state.screen === 'library'
      || state.screen === 'mode-picker'
      || state.screen === 'name-entry'
      || state.screen === 'room-code'
      || (state.screen === 'recovery' && ['home', 'delete-local', 'delete-mp'].includes(state.recoverySub));
    if (state.screen === 'recovery' && state.recoverySub === 'reconnecting') {
      shell.dataset.sb = 'cur-cover';
    } else if (usesLibSurface) {
      shell.dataset.sb = state.theme === 'dark' ? 'cur-lib-dark' : 'cur-lib-light';
    } else {
      shell.dataset.sb = state.theme === 'dark' ? 'cur-leg-dark' : 'cur-leg-light';
    }

    let body = '';
    switch (state.screen) {
      case 'library': body = renderCurrentHome(false); break;
      case 'mode-picker': body = renderCurrentModePicker(); break;
      case 'permission': body = renderCurrentPermission(); break;
      case 'name-entry': body = renderCurrentNameEntry(); break;
      case 'room-code': body = renderCurrentRoomCode(); break;
      case 'waiting': body = renderCurrentWaiting(); break;
      case 'lobby': body = renderCurrentLobby(); break;
      case 'recovery': body = renderCurrentRecovery(); break;
      case 'settings': body = renderCurrentSettings(); break;
      case 'profile': body = renderCurrentProfileAbsent(); break;
    }

    const dir = state.locale === 'ar' ? 'rtl' : 'ltr';
    vp.innerHTML = `<div class="app-root app-cur" dir="${dir}" data-theme="${state.theme}" data-reduced-motion="${state.reducedMotion}">
      ${body}
      ${renderModal('current')}
      ${state.toast ? `<div class="app-toast" role="status">${esc(state.toast)}</div>` : ''}
    </div>`;

    if (state.screen === 'profile') {
      foot.textContent = 'Current production Parlor does not include a Profile screen; this slot marks Proposed-only scope honestly.';
    } else {
      foot.textContent = cap
        ? `Interactive Current UI (faithful to ${cap.platform} capture). Toggle “Real Capture” above to inspect the original PNG.`
        : 'Interactive Current UI reconstructed faithfully from production Compose source (no native/desktop capture exists for this state).';
    }
  }

  function renderProposedViewport() {
    const shell = document.getElementById('device-shell-proposed');
    const vp = document.getElementById('viewport-proposed');
    const foot = document.getElementById('proposed-footnote');

    if (state.screen === 'recovery' && state.recoverySub === 'reconnecting') {
      shell.dataset.sb = 'pro-cover';
    } else {
      shell.dataset.sb = state.theme === 'dark' ? 'pro-dark' : 'pro-light';
    }

    let body = '';
    switch (state.screen) {
      case 'library': body = renderProposedHome(false); break;
      case 'mode-picker': body = renderProposedModePicker(); break;
      case 'permission': body = renderProposedPermission(); break;
      case 'name-entry': body = renderProposedNameEntry(); break;
      case 'room-code': body = renderProposedRoomCode(); break;
      case 'waiting': body = renderProposedWaiting(); break;
      case 'lobby': body = renderProposedLobby(); break;
      case 'recovery': body = renderProposedRecovery(); break;
      case 'settings': body = renderProposedSettings(); break;
      case 'profile': body = renderProposedProfile(); break;
    }

    const dir = state.locale === 'ar' ? 'rtl' : 'ltr';
    vp.innerHTML = `<div class="app-root app-pro" dir="${dir}" data-theme="${state.theme}" data-reduced-motion="${state.reducedMotion}">
      ${body}
      ${renderModal('proposed')}
      ${state.toast ? `<div class="app-toast" role="status">${esc(state.toast)}</div>` : ''}
    </div>`;

    foot.textContent = state.screen === 'profile'
      ? 'Proposed-only Profile prototype — local browser storage persists your display name, avatar, and illustrative demo results across reloads.'
      : 'Interactive Proposed Redesign (v3 Obsidian Amber) — clicks stay synced with Current so you can compare every tap fairly.';
  }

  function renderChrome() {
    document.body.dataset.compare = state.compare;
    document.body.dataset.vp = state.viewport;

    document.querySelectorAll('[data-set-compare]').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.setCompare === state.compare));
    });
    document.querySelectorAll('[data-set-locale]').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.setLocale === state.locale));
    });
    document.querySelectorAll('[data-set-theme]').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.setTheme === state.theme));
    });
    document.querySelectorAll('[data-set-vp]').forEach((b) => {
      b.setAttribute('aria-pressed', String(b.dataset.setVp === state.viewport));
    });

    const rail = document.getElementById('screen-rail');
    rail.innerHTML = SCREENS.map((sc) => {
      const dotCls = sc.evidence === 'native'
        ? 'dot-native'
        : sc.evidence === 'desktop'
          ? 'dot-desktop'
          : sc.evidence === 'proposed' ? 'dot-proposed' : 'dot-recon';
      return `<button type="button" class="wb-rail-btn" role="tab" aria-selected="${sc.id === state.screen}" data-go-screen="${sc.id}">
        <span class="wb-rail-dot ${dotCls}" aria-hidden="true"></span>
        <span class="wb-rail-num">${sc.num}</span>
        <span>${esc(sc.label)}</span>
        ${sc.proposedOnly ? '<span class="wb-rail-tag">New</span>' : ''}
      </button>`;
    }).join('');

    const ev = effectiveEvidence();
    const badge = document.getElementById('current-evidence-badge');
    const evCls = ev.kind === 'native'
      ? 'ev-native'
      : ev.kind === 'desktop'
        ? 'ev-desktop'
        : ev.kind === 'proposed' ? 'ev-proposed' : 'ev-recon';
    badge.className = 'wb-evidence-badge ' + evCls;
    badge.textContent = ev.text;

    const cap = resolveCapture();
    const toggle = document.getElementById('current-mode-toggle');
    if (cap) {
      toggle.hidden = false;
      toggle.querySelectorAll('[data-current-view]').forEach((b) => {
        b.setAttribute('aria-pressed', String(b.dataset.currentView === state.currentView));
      });
    } else {
      toggle.hidden = true;
      state.currentView = 'interactive';
    }

    renderFixtureBar();
    renderRationale();
  }

  function renderFixtureBar() {
    const bar = document.getElementById('fixture-bar');
    const btns = [];
    const btn = (label, fx, val, pressed) =>
      `<button type="button" class="wb-fx-btn" data-fx="${fx}" data-val="${val}" aria-pressed="${Boolean(pressed)}">${esc(label)}</button>`;

    if (state.screen === 'library') {
      btns.push(btn('Default Catalog', 'lib-state', 'default', !state.homeShowSaved && !state.homeRecoveryLoading && !state.homeRecoveryUnavailable && state.filter !== 'empty'));
      btns.push(btn('With Saved Sessions', 'lib-state', 'saved', state.homeShowSaved));
      btns.push(btn('Loading Recovery', 'lib-state', 'loading', state.homeRecoveryLoading));
      btns.push(btn('Recovery Error', 'lib-state', 'unavail', state.homeRecoveryUnavailable));
      btns.push(btn('Fixture: Empty Filter', 'lib-state', 'empty', state.filter === 'empty'));
    } else if (state.screen === 'mode-picker') {
      GAMES.forEach((g) => {
        btns.push(btn(`${g.title.en}${g.supportsLocal ? '' : ' (LAN)'}`, 'pick-game', g.id, state.selectedGame === g.id));
      });
    } else if (state.screen === 'permission') {
      btns.push(btn('Host Flow', 'set-role', 'host', state.role === 'host'));
      btns.push(btn('Join Flow', 'set-role', 'peer', state.role === 'peer'));
      btns.push('<span class="wb-fx-sep" aria-hidden="true"></span>');
      btns.push(btn('Default Rationale', 'perm-state', 'ready', state.permissionState === 'ready'));
      btns.push(btn('Check LAN Retry', 'perm-state', 'unclassified', state.permissionState === 'unclassified'));
      btns.push(btn('Blocked (Settings)', 'perm-state', 'blocked', state.permissionState === 'blocked'));
    } else if (state.screen === 'name-entry') {
      btns.push(btn('Host Variant', 'set-role', 'host', state.role === 'host'));
      btns.push(btn('Peer Variant', 'set-role', 'peer', state.role === 'peer'));
      btns.push('<span class="wb-fx-sep" aria-hidden="true"></span>');
      btns.push(btn('Fill Sample Name', 'fill-name', '1', false));
      btns.push(btn('Clear Name', 'clear-name', '1', false));
      btns.push(btn('Simulated Keyboard', 'toggle-kb', '1', state.keyboardOpen));
    } else if (state.screen === 'room-code') {
      btns.push(btn('Fill Valid Code (WX2Y3Z)', 'fill-code', 'WX2Y3Z', state.roomCode === 'WX2Y3Z' && !state.codeError));
      btns.push(btn('Partial (WX2)', 'fill-code', 'WX2', state.roomCode === 'WX2'));
      btns.push(btn('Incompatible Room Error', 'code-err', '1', Boolean(state.codeError)));
      btns.push(btn('Simulated Keyboard', 'toggle-kb', '1', state.keyboardOpen));
    } else if (state.screen === 'waiting') {
      btns.push(btn('Host Opening Table', 'wait-state', 'host-opening', state.waitingState === 'host-opening'));
      btns.push(btn('Peer Finding Room', 'wait-state', 'peer-finding', state.waitingState === 'peer-finding'));
      btns.push(btn('Peer Admitted · Waiting', 'wait-state', 'peer-awaiting-host', state.waitingState === 'peer-awaiting-host'));
      btns.push(btn('LAN Error State', 'wait-state', 'connection-error', state.waitingState === 'connection-error'));
    } else if (state.screen === 'lobby') {
      btns.push(btn('Simulate Join Request +', 'add-req', '1', false));
      btns.push(btn('Switch Game: Dominoes (2–4p)', 'pick-game', 'egyptian-dominoes', state.selectedGame === 'egyptian-dominoes'));
      btns.push(btn('Switch Game: Ghamza (3–12p)', 'pick-game', 'ghamza', state.selectedGame === 'ghamza'));
      btns.push(btn('Switch Game: Whodunit (6p)', 'pick-game', 'whodunit', state.selectedGame === 'whodunit'));
      btns.push(btn('End Room Dialog', 'open-exit', '1', state.modal === 'exit-host'));
    } else if (state.screen === 'recovery') {
      btns.push(btn('Home Continue Cards', 'rec-sub', 'home', state.recoverySub === 'home' && !state.modal));
      btns.push(btn('Local Resume Failure', 'rec-sub', 'failure', state.recoverySub === 'failure'));
      btns.push(btn('Delete Local Dialog', 'rec-sub', 'delete-local', state.modal === 'delete-local'));
      btns.push(btn('Delete Multiplayer Dialog', 'rec-sub', 'delete-mp', state.modal === 'delete-mp'));
      btns.push(btn('Reconnecting Privacy Cover', 'rec-sub', 'reconnecting', state.recoverySub === 'reconnecting'));
      btns.push(btn('Table Ended', 'rec-sub', 'ended', state.recoverySub === 'ended'));
    } else if (state.screen === 'settings') {
      btns.push(btn('Normal State', 'settings-err', '0', !state.settingsSaveError));
      btns.push(btn('Simulate Save Failure', 'settings-err', '1', state.settingsSaveError));
      btns.push(btn('Reduced Motion', 'toggle-motion-fx', '1', state.reducedMotion));
    } else if (state.screen === 'profile') {
      btns.push(btn('Edit Profile Form', 'prof-edit', '1', state.profileEditing));
      btns.push(btn('Demo: + Win', 'prof-rec', 'win', false));
      btns.push(btn('Demo: + Loss', 'prof-rec', 'loss', false));
      btns.push(btn('Demo: + Tie', 'prof-rec', 'tie', false));
      btns.push(btn('Demo: + Unscored', 'prof-rec', 'unscored', false));
      btns.push('<span class="wb-fx-sep" aria-hidden="true"></span>');
      btns.push(btn('Reset Local Profile…', 'prof-reset', '1', state.modal === 'reset-profile'));
    }

    bar.innerHTML = `<span class="wb-fx-label">Fixture controls:</span>${btns.join('')}`;
  }

  function renderRationale() {
    const sc = SCREENS.find((s) => s.id === state.screen);
    const panel = document.getElementById('rationale-panel');
    panel.innerHTML = `<div>
      <h2 id="rationale-heading" class="rat-head">Decision Rationale — ${esc(sc.num)}. ${esc(sc.label)}</h2>
      <ul class="rat-list">${sc.rationale.map((r) => `<li>${r}</li>`).join('')}</ul>
    </div>
    <div class="rat-meta-box">
      <p class="rat-meta-title">Contract &amp; Evidence Integrity</p>
      <p>${esc(sc.contractNote)}</p>
      <p><strong>Legend:</strong> Green dot = native iOS/Android capture · Gold dot = seeded Desktop fixture · Slate dot = reconstructed from Kotlin source · Orange dot = Proposed-only addition.</p>
    </div>`;
  }

  function renderDevices() {
    renderCurrentViewport();
    renderProposedViewport();
  }

  function renderAll() {
    renderChrome();
    renderDevices();
  }

  // =========================================================================
  // Illustrative Demo Fixture Recorder (explicit opt-in only)
  // =========================================================================

  const BASE_DURATIONS = {
    'whodunit': 18,
    'mafia': 22,
    'last-light': 12,
    'egyptian-dominoes': 15,
    'ghamza': 10,
    'word-impostor': 14
  };

  function recordIllustrativeMatch(outcome) {
    const gameId = state.fixtureGameId || 'egyptian-dominoes';
    const base = BASE_DURATIONS[gameId] || 14;
    const stepVar = (profileStore.stats.history.length % 4) * 3;
    const durationMin = base + stepVar;
    const entry = {
      id: `fx-${Date.now()}-${profileStore.stats.history.length}`,
      gameId,
      outcome,
      mode: outcome === 'unscored' ? 'pass-and-play' : 'lan',
      durationMin,
      illustrative: true,
      recordedAt: Date.now()
    };
    profileStore.stats.history.unshift(entry);
    if (profileStore.stats.history.length > 50) {
      profileStore.stats.history.length = 50;
    }
    saveProfileStore(profileStore);
    renderAll();
    const g = GAMES.find((x) => x.id === gameId) || GAMES[0];
    const msg = state.locale === 'ar'
      ? `تم تسجيل نتيجة توضيحية (${g.title.ar})`
      : `Recorded demo fixture result (${g.title.en} · ${durationMin}m)`;
    showToast(msg);
  }

  // =========================================================================
  // Event Handling (Delegated, zero inline handlers, live input sync)
  // =========================================================================

  function handleAppAction(act, el) {
    switch (act) {
      case 'nav-games':
        state.screen = 'library';
        state.modal = null;
        renderAll();
        break;
      case 'nav-profile':
        state.screen = 'profile';
        state.modal = null;
        if (profileStore.profile) {
          state.profileDraftName = profileStore.profile.displayName;
          state.profileDraftAvatar = profileStore.profile.avatarId;
          state.profileEditing = false;
        } else {
          state.profileEditing = true;
        }
        renderAll();
        break;
      case 'nav-settings':
        state.screen = 'settings';
        state.modal = null;
        renderAll();
        break;
      case 'select-featured':
        state.featuredGame = el.dataset.game;
        renderDevices();
        break;
      case 'featured-prev': {
        const i = GAMES.findIndex((g) => g.id === state.featuredGame);
        state.featuredGame = GAMES[(i - 1 + GAMES.length) % GAMES.length].id;
        renderDevices();
        break;
      }
      case 'featured-next': {
        const i = GAMES.findIndex((g) => g.id === state.featuredGame);
        state.featuredGame = GAMES[(i + 1) % GAMES.length].id;
        renderDevices();
        break;
      }
      case 'play-featured':
        state.selectedGame = state.featuredGame;
        state.screen = 'mode-picker';
        state.lobbyPreset = 0;
        renderAll();
        break;
      case 'quick-join':
        state.selectedGame = state.featuredGame || 'egyptian-dominoes';
        state.role = 'peer';
        state.permissionState = 'ready';
        state.modal = null;
        if (profileStore.profile) {
          state.playerName = profileStore.profile.displayName;
          state.skippedNameEntry = true;
          state.screen = 'room-code';
          state.codeError = null;
          renderAll();
          showToast(state.locale === 'ar'
            ? `تعبئة تلقائية باسم ${state.playerName}`
            : `Prefilled seat as ${state.playerName}`);
        } else {
          state.skippedNameEntry = false;
          state.screen = 'permission';
          renderAll();
        }
        break;
      case 'set-filter':
        state.filter = el.dataset.filter;
        renderAll();
        break;
      case 'select-game':
        state.selectedGame = el.dataset.game;
        state.screen = 'mode-picker';
        state.lobbyPreset = 0;
        renderAll();
        break;
      case 'go-library':
        state.screen = 'library';
        state.modal = null;
        renderAll();
        break;
      case 'go-mode-picker':
        state.screen = 'mode-picker';
        state.modal = null;
        renderAll();
        break;
      case 'go-permission':
        state.screen = 'permission';
        state.keyboardOpen = false;
        renderAll();
        break;
      case 'go-name-entry':
        state.screen = 'name-entry';
        state.saveNameToProfile = !profileStore.profile;
        renderAll();
        break;
      case 'change-seat-name':
        if (!state.playerName.trim() && profileStore.profile) {
          state.playerName = profileStore.profile.displayName;
        }
        state.saveNameToProfile = false;
        state.screen = 'name-entry';
        renderAll();
        break;
      case 'choose-pass-and-play':
        state.modal = 'pass-and-play-preview';
        renderDevices();
        break;
      case 'choose-host':
        state.role = 'host';
        state.screen = 'permission';
        state.permissionState = 'ready';
        state.modal = null;
        renderAll();
        break;
      case 'choose-join':
        state.role = 'peer';
        state.screen = 'permission';
        state.permissionState = 'ready';
        state.modal = null;
        renderAll();
        break;
      case 'perm-continue':
        state.permissionState = 'ready';
        if (profileStore.profile && profileStore.profile.displayName) {
          state.playerName = profileStore.profile.displayName;
          state.skippedNameEntry = true;
          state.screen = state.role === 'host' ? 'lobby' : 'room-code';
          state.codeError = null;
          renderAll();
          showToast(state.locale === 'ar'
            ? `تم استخدام ملفك المحلي «${state.playerName}» وتخطي تكرار الاسم`
            : `Prefilled “${state.playerName}” from local Profile (skipped duplicate entry)`);
        } else {
          state.skippedNameEntry = false;
          state.saveNameToProfile = true;
          state.screen = 'name-entry';
          renderAll();
        }
        break;
      case 'toggle-save-name-profile':
        state.saveNameToProfile = !state.saveNameToProfile;
        renderDevices();
        break;
      case 'sim-open-settings':
        showToast(state.locale === 'ar' ? 'محاكاة: فتح إعدادات النظام للشبكة المحلية' : 'Fixture: opens system Local Network settings');
        break;
      case 'submit-name':
        if (!isValidName(state.playerName)) return;
        state.keyboardOpen = false;
        if (state.saveNameToProfile) {
          const clean = state.playerName.trim().slice(0, 20);
          const avatarId = profileStore.profile ? profileStore.profile.avatarId : (state.profileDraftAvatar || 'lantern');
          profileStore.profile = { displayName: clean, avatarId, updatedAt: Date.now() };
          saveProfileStore(profileStore);
          state.profileDraftName = clean;
          state.profileDraftAvatar = avatarId;
          state.profileEditing = false;
        }
        if (state.role === 'host') {
          state.screen = 'lobby';
        } else {
          state.screen = 'room-code';
          state.codeError = null;
        }
        renderAll();
        break;
      case 'submit-code':
        if (!isValidRoomCode(state.roomCode)) return;
        state.keyboardOpen = false;
        if (state.roomCode === 'WRONG9') {
          state.codeError = 'incompatible';
          renderAll();
        } else {
          state.codeError = null;
          state.lobbyCode = state.roomCode;
          state.waitingState = 'peer-awaiting-host';
          state.screen = 'waiting';
          renderAll();
        }
        break;
      case 'retry-waiting':
        state.waitingState = 'peer-awaiting-host';
        renderAll();
        showToast(state.locale === 'ar' ? 'تمت إعادة الاتصال بالغرفة' : 'Reconnected to room');
        break;
      case 'copy-code':
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(state.lobbyCode).catch(() => {});
        }
        showToast(t().copiedToast);
        break;
      case 'approve-req': {
        const idx = state.lobbyPending.findIndex((r) => r.id === el.dataset.req);
        if (idx !== -1) {
          const [player] = state.lobbyPending.splice(idx, 1);
          state.lobbyConnected.push(player);
          renderDevices();
          announce(`Approved ${player.en}`);
        }
        break;
      }
      case 'decline-req': {
        const idx = state.lobbyPending.findIndex((r) => r.id === el.dataset.req);
        if (idx !== -1) {
          const [player] = state.lobbyPending.splice(idx, 1);
          renderDevices();
          announce(`Declined ${player.en}`);
        }
        break;
      }
      case 'set-preset':
        state.lobbyPreset = Number(el.dataset.preset) || 0;
        renderDevices();
        break;
      case 'start-table':
        showToast(state.locale === 'ar' ? 'اكتملت الرحلة المشتركة — تبدأ اللعبة الآن!' : 'Shared journey complete — table starts!');
        break;
      case 'open-exit-modal':
        state.modal = state.screen === 'lobby' ? 'exit-host' : 'exit-peer';
        renderDevices();
        break;
      case 'confirm-exit-room':
        state.modal = null;
        state.screen = 'library';
        renderAll();
        showToast(state.locale === 'ar' ? 'تمت المغادرة والعودة للمكتبة' : 'Left room and returned to Library');
        break;
      case 'open-resume-failure':
        state.screen = 'recovery';
        state.recoverySub = 'failure';
        state.modal = null;
        renderAll();
        break;
      case 'open-reconnecting':
        state.screen = 'recovery';
        state.recoverySub = 'reconnecting';
        state.modal = null;
        renderAll();
        break;
      case 'open-delete-local':
        state.modal = 'delete-local';
        renderDevices();
        break;
      case 'open-delete-mp':
        state.modal = 'delete-mp';
        renderDevices();
        break;
      case 'confirm-delete-local':
        state.savedLocal = false;
        state.modal = null;
        if (state.recoverySub === 'failure') state.recoverySub = 'home';
        renderAll();
        showToast(state.locale === 'ar' ? 'تم حذف الجلسة المحلية' : 'Saved local session removed');
        break;
      case 'confirm-delete-mp':
        state.savedMp = false;
        state.modal = null;
        renderAll();
        showToast(state.locale === 'ar' ? 'تم حذف بيانات العودة' : 'Multiplayer rejoin access removed');
        break;
      case 'close-modal':
        state.modal = null;
        renderAll();
        break;
      case 'retry-recovery':
        state.homeRecoveryUnavailable = false;
        state.homeShowSaved = true;
        renderAll();
        break;
      case 'sim-retry-save':
        showToast(state.locale === 'ar' ? 'محاكاة: إعادة فحص الحفظ…' : 'Fixture: retried unreadable save');
        break;
      case 'set-lang-opt':
        state.settingsLang = el.dataset.val;
        if (el.dataset.val === 'ar' || el.dataset.val === 'en') {
          state.locale = el.dataset.val;
        }
        renderAll();
        break;
      case 'set-app-opt':
        state.settingsApp = el.dataset.val;
        if (el.dataset.val === 'light' || el.dataset.val === 'dark') {
          state.theme = el.dataset.val;
        }
        renderAll();
        break;
      case 'toggle-motion':
        state.reducedMotion = !state.reducedMotion;
        renderAll();
        break;
      // Proposed Profile actions
      case 'edit-profile':
        state.profileEditing = true;
        state.profileDraftName = profileStore.profile ? profileStore.profile.displayName : state.profileDraftName;
        state.profileDraftAvatar = profileStore.profile ? profileStore.profile.avatarId : state.profileDraftAvatar;
        renderAll();
        break;
      case 'cancel-profile-edit':
        state.profileEditing = false;
        if (profileStore.profile) {
          state.profileDraftName = profileStore.profile.displayName;
          state.profileDraftAvatar = profileStore.profile.avatarId;
        }
        renderAll();
        break;
      case 'select-avatar':
        state.profileDraftAvatar = el.dataset.avatar;
        renderDevices();
        break;
      case 'save-profile': {
        const clean = state.profileDraftName.trim().slice(0, 20);
        if (!clean) return;
        const avatarId = AVATARS.some((a) => a.id === state.profileDraftAvatar) ? state.profileDraftAvatar : 'lantern';
        profileStore.profile = { displayName: clean, avatarId, updatedAt: Date.now() };
        saveProfileStore(profileStore);
        state.playerName = clean;
        state.profileDraftName = clean;
        state.profileDraftAvatar = avatarId;
        state.profileEditing = false;
        renderAll();
        showToast(state.locale === 'ar'
          ? `تم حفظ الملف المحلي «${clean}»`
          : `Saved local Profile “${clean}”`);
        break;
      }
      case 'pick-fx-game':
        state.fixtureGameId = el.dataset.game;
        renderDevices();
        break;
      case 'record-fixture':
        recordIllustrativeMatch(el.dataset.outcome || 'win');
        break;
      case 'open-reset-profile':
        state.modal = 'reset-profile';
        renderDevices();
        break;
      case 'confirm-reset-profile':
        clearProfileStore();
        state.modal = null;
        state.playerName = '';
        state.profileDraftName = '';
        state.profileDraftAvatar = 'lantern';
        state.profileEditing = true;
        state.skippedNameEntry = false;
        renderAll();
        showToast(state.locale === 'ar' ? 'تم مسح الملف والإحصائيات المحلية' : 'Local profile and stats cleared');
        break;
    }
  }

  function handleFixtureAction(fx, val) {
    switch (fx) {
      case 'lib-state':
        state.homeShowSaved = val === 'saved';
        state.homeRecoveryLoading = val === 'loading';
        state.homeRecoveryUnavailable = val === 'unavail';
        state.filter = val === 'empty' ? 'empty' : 'all';
        if (val === 'saved') { state.savedLocal = true; state.savedMp = true; }
        renderAll();
        break;
      case 'pick-game':
        state.selectedGame = val;
        state.lobbyPreset = 0;
        renderAll();
        break;
      case 'set-role':
        state.role = val;
        renderAll();
        break;
      case 'perm-state':
        state.permissionState = val;
        renderAll();
        break;
      case 'fill-name':
        state.playerName = state.locale === 'ar' ? 'ليلى' : 'Layla';
        renderDevices();
        break;
      case 'clear-name':
        state.playerName = '';
        renderDevices();
        break;
      case 'toggle-kb':
        state.keyboardOpen = !state.keyboardOpen;
        renderAll();
        break;
      case 'fill-code':
        state.roomCode = normalizeRoomCode(val);
        state.codeError = null;
        renderAll();
        break;
      case 'code-err':
        state.roomCode = 'WRONG9';
        state.codeError = state.codeError ? null : 'incompatible';
        renderAll();
        break;
      case 'wait-state':
        state.waitingState = val;
        renderAll();
        break;
      case 'add-req': {
        const f = EXTRA_FRIENDS[state.extraFriendIdx % EXTRA_FRIENDS.length];
        state.extraFriendIdx++;
        state.lobbyPending.push({ id: `fx-${state.extraFriendIdx}`, en: f.en, ar: f.ar });
        renderDevices();
        showToast(state.locale === 'ar' ? `طلب انضمام جديد من ${f.ar}` : `Simulated join request from ${f.en}`);
        break;
      }
      case 'open-exit':
        state.modal = 'exit-host';
        renderDevices();
        break;
      case 'rec-sub':
        state.recoverySub = val;
        state.savedLocal = true;
        state.savedMp = true;
        state.modal = val === 'delete-local' ? 'delete-local' : val === 'delete-mp' ? 'delete-mp' : null;
        renderAll();
        break;
      case 'settings-err':
        state.settingsSaveError = val === '1';
        renderAll();
        break;
      case 'toggle-motion-fx':
        state.reducedMotion = !state.reducedMotion;
        renderAll();
        break;
      case 'prof-edit':
        state.profileEditing = !state.profileEditing;
        renderAll();
        break;
      case 'prof-rec':
        recordIllustrativeMatch(val);
        break;
      case 'prof-reset':
        state.modal = 'reset-profile';
        renderAll();
        break;
    }
  }

  // Preserve cursor/focus when typing inside Name, Profile Name, or Room Code inputs
  function handleLiveInput(inputEl) {
    const kind = inputEl.dataset.input;
    if (kind === 'name') {
      state.playerName = inputEl.value.slice(0, 20);
      const valid = isValidName(state.playerName);
      const preview = state.playerName.trim() || (state.locale === 'ar' ? 'اسمك هنا' : 'Your seat name');
      const initial = preview.charAt(0).toUpperCase();
      document.querySelectorAll('[data-input="name"]').forEach((el) => {
        if (el !== inputEl) el.value = state.playerName;
      });
      document.querySelectorAll('[data-name-count]').forEach((el) => {
        el.textContent = `${state.playerName.length}/20`;
      });
      document.querySelectorAll('[data-name-preview]').forEach((el) => {
        el.textContent = preview;
      });
      document.querySelectorAll('[data-name-avatar]').forEach((el) => {
        el.textContent = initial;
      });
      document.querySelectorAll('[data-submit-name]').forEach((btn) => {
        btn.disabled = !valid;
      });
    } else if (kind === 'profile-name') {
      state.profileDraftName = inputEl.value.slice(0, 20);
      const valid = isValidName(state.profileDraftName);
      document.querySelectorAll('[data-profile-name-count]').forEach((el) => {
        el.textContent = `${state.profileDraftName.length}/20`;
      });
      document.querySelectorAll('[data-submit-profile]').forEach((btn) => {
        btn.disabled = !valid;
      });
    } else if (kind === 'code') {
      const norm = normalizeRoomCode(inputEl.value);
      state.roomCode = norm;
      state.codeError = null;
      if (inputEl.value !== norm) inputEl.value = norm;
      const valid = isValidRoomCode(norm);
      const s = t();
      document.querySelectorAll('[data-input="code"]').forEach((el) => {
        if (el !== inputEl) el.value = norm;
      });
      document.querySelectorAll('[data-code-slots]').forEach((el) => {
        el.innerHTML = renderCodeSlotsHtml(norm);
      });
      document.querySelectorAll('[data-code-count]').forEach((el) => {
        el.textContent = `${norm.length}/6`;
      });
      document.querySelectorAll('[data-submit-code]').forEach((btn) => {
        btn.disabled = !valid;
        if (btn.classList.contains('pro-btn')) {
          btn.textContent = valid ? s.findRoom : s.codeNeededHint(norm.length);
        }
      });
    }
  }

  function bindEvents() {
    document.addEventListener('click', (e) => {
      const target = e.target.closest('button, a');
      if (!target) return;

      if (target.dataset.setCompare) {
        state.compare = target.dataset.setCompare;
        renderChrome();
        return;
      }
      if (target.dataset.setLocale) {
        state.locale = target.dataset.setLocale;
        state.settingsLang = state.locale;
        renderAll();
        return;
      }
      if (target.dataset.setTheme) {
        state.theme = target.dataset.setTheme;
        state.settingsApp = state.theme;
        renderAll();
        return;
      }
      if (target.dataset.setVp) {
        state.viewport = target.dataset.setVp;
        renderAll();
        return;
      }
      if (target.dataset.goScreen) {
        state.screen = target.dataset.goScreen;
        state.modal = null;
        if (state.screen === 'recovery') {
          state.recoverySub = 'home';
          state.savedLocal = true;
          state.savedMp = true;
        }
        if (state.screen === 'profile' && profileStore.profile) {
          state.profileEditing = false;
        }
        renderAll();
        return;
      }
      if (target.dataset.currentView) {
        state.currentView = target.dataset.currentView;
        renderChrome();
        renderCurrentViewport();
        return;
      }
      if (target.id === 'reset-journey-btn') {
        const keep = { locale: state.locale, theme: state.theme, viewport: state.viewport, compare: state.compare };
        state = Object.assign(DEFAULT_STATE(), keep);
        renderAll();
        showToast(state.locale === 'ar' ? 'تمت إعادة ضبط الرحلة (مع حفظ ملفك المحلي)' : 'Journey reset to Library (local Profile preserved)');
        return;
      }
      if (target.dataset.fx) {
        handleFixtureAction(target.dataset.fx, target.dataset.val);
        return;
      }
      if (target.dataset.act) {
        handleAppAction(target.dataset.act, target);
      }
    });

    document.addEventListener('input', (e) => {
      if (e.target && e.target.dataset && e.target.dataset.input) {
        handleLiveInput(e.target);
      }
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && state.modal) {
        state.modal = null;
        renderAll();
      }
      if (e.key === 'Enter' && e.target && e.target.dataset) {
        if (e.target.dataset.input === 'name' && isValidName(state.playerName)) {
          handleAppAction('submit-name', e.target);
        } else if (e.target.dataset.input === 'profile-name' && isValidName(state.profileDraftName)) {
          handleAppAction('save-profile', e.target);
        } else if (e.target.dataset.input === 'code' && isValidRoomCode(state.roomCode)) {
          handleAppAction('submit-code', e.target);
        }
      }
    });
  }

  document.addEventListener('DOMContentLoaded', () => {
    bindEvents();
    renderAll();
  });
})();
