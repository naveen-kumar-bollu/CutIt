# License information

The in-app license list uses the checked-in files in `app/src/main/assets/licenses` in both debug and release builds. Google’s OSS licenses plugin generates a placeholder for debug builds.

After changing dependencies, generate the release license resources with `gradlew.bat :app:releaseOssLicensesTask`. Copy `third_party_license_metadata` to `app/src/main/assets/licenses/metadata` and `third_party_licenses` to `app/src/main/assets/licenses/text` from `app/build/generated/res/releaseOssLicensesTask/raw`. Review the generated list and include any notices required by native dependencies.
