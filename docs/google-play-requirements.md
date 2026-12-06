# Google Play release checklist v0.1

Project owner reports a personal developer account created in 2016. The specific closed-testing requirement for personal accounts created after 13 November 2023 (12 testers opted in for 14 continuous days) therefore does not apply on that basis. Verify actual production access in Play Console before release.

Self-authored unit/UI tests are not generally mandatory for publication; project policy nevertheless requires regression checks. Provide reviewer access and instructions for restricted functionality, including demo mode and real test access if necessary. Demo mode does not guarantee approval. Review pre-launch reports when available.

Before release verify current target API requirements, Data safety, privacy policy, permissions and background location declarations/disclosure and consent if applicable. Geofencing must justify background location where requested. Check actual behavior on real devices. Do not submit or publish without user approval.

Official references (recheck current requirements before release):
- https://support.google.com/googleplay/android-developer/answer/14151465
- https://support.google.com/googleplay/android-developer/answer/15748846
- https://support.google.com/googleplay/android-developer/answer/9842757
- https://developer.android.com/training/testing/fundamentals/test-doubles
- https://developer.android.com/studio/test/test-in-android-studio
