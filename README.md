<h1 align="center">Jellyfin for Android TV IPTV 直播适老化改造</h1>
<h3 align="center">Part of the <a href="https://jellyfin.org">Jellyfin Project</a></h3>

---

<p align="center">
<img alt="Logo banner" src="https://raw.githubusercontent.com/jellyfin/jellyfin-ux/master/branding/SVG/banner-logo-solid.svg?sanitize=true"/>
<br/><br/>
<a href="https://github.com/jellyfin/jellyfin-androidtv">
<img alt="GPL 2.0 License" src="https://img.shields.io/github/license/jellyfin/jellyfin-androidtv.svg"/>
</a>
<a href="https://github.com/jellyfin/jellyfin-androidtv/releases">
<img alt="Current Release" src="https://img.shields.io/github/release/jellyfin/jellyfin-androidtv.svg"/>
</a>
<a href="https://translate.jellyfin.org/projects/jellyfin-android/jellyfin-androidtv/">
<img alt="Translation Status" src="https://translate.jellyfin.org/widgets/jellyfin-android/-/jellyfin-androidtv/svg-badge.svg"/>
</a>
<br/>
<a href="https://opencollective.com/jellyfin">
<img alt="Donate" src="https://img.shields.io/opencollective/all/jellyfin.svg?label=backers"/>
</a>
<a href="https://features.jellyfin.org">
<img alt="Feature Requests" src="https://img.shields.io/badge/fider-vote%20on%20features-success.svg"/>
</a>
<a href="https://matrix.to/#/+jellyfin:matrix.org">
<img alt="Chat on Matrix" src="https://img.shields.io/matrix/jellyfin:matrix.org.svg?logo=matrix"/>
</a>
<br/>
<a href="https://play.google.com/store/apps/details?id=org.jellyfin.androidtv">
<img width="153" alt="Jellyfin on Google Play" src="https://jellyfin.org/images/store-icons/google-play.png"/>
</a>
<a href="https://www.amazon.com/gp/aw/d/B07TX7Z725">
<img width="153" alt="Jellyfin on Amazon Appstore" src="https://jellyfin.org/images/store-icons/amazon.png"/>
</a>
<a href="https://f-droid.org/en/packages/org.jellyfin.androidtv/">
<img width="153" alt="Jellyfin on F-Droid" src="https://jellyfin.org/images/store-icons/fdroid.png"/>
</a>
<br/>
<a href="https://repo.jellyfin.org/releases/client/androidtv/">Download archive</a>
</p>

Jellyfin for Android TV is a Jellyfin client for Android TV, Nvidia Shield, and Amazon Fire TV devices. We welcome all contributions and pull
requests! If you have a larger feature in mind please open an issue so we can discuss the implementation before you start.

## 适老化电视直播（本 Fork）

本仓库在上游 Jellyfin Android TV 基础上，增加了面向**老人电视盒子**的 kiosk 直播模式：开机即用、大字列表、遥控器九键就能看节目，尽量少菜单、少设置、少误操作。

**使用前提：**

- Jellyfin Server 已配置可用的**直播源**（Live TV）
- 一台已 **root** 的 Android 电视盒子（便于写入系统属性、设为 HOME 启动器）

编译后 `KIOSK_MODE` 默认开启，应用可作为系统 **HOME 启动器**，登录成功后直接进入「电视直播」频道列表，而不是经典媒体库首页。

### 界面长什么样

大标题、大台号、大频道名、粗焦点框；可选显示台标与当前节目。标题旁会显示本机 IP，方便家人远程协助排查网络。

频道列表会自动整理，避免给老人家造成负担：

- **屏蔽 4K / UHD 节目**，减轻家庭带宽和盒子解码压力
- **同名频道只保留一个**，列表更短、更好选

<p align="center">
  <img src="docs/kiosk/01-channel-list.png" alt="适老化频道列表" width="720"/>
  <br/>
  <em>频道列表：大字体、高对比、一行一个频道</em>
</p>

<p align="center">
  <img src="docs/kiosk/02-channel-focus.png" alt="焦点切换与台标" width="720"/>
  <br/>
  <em>上下键移动焦点，蓝框表示当前选中；有台标时一并显示</em>
</p>

开机若出问题，用「电视 → 路由器 → 影视服务器」图示标红断点，方便家里人一眼看懂：

<p align="center">
  <img src="docs/kiosk/03-no-network.png" alt="开机无网络" width="720"/>
  <br/>
  <em>电视没有连上网络：第一段线断了，请检查网线或路由器</em>
</p>

<p align="center">
  <img src="docs/kiosk/04-server-unavailable.png" alt="连不上服务器" width="720"/>
  <br/>
  <em>网络通，但连不上影视服务器：请联系家人排查服务器</em>
</p>

### 老人家怎么操作

准备一台常见的简易遥控器即可（方向键 + 确认 + 返回 + 数字键更佳），不必使用复杂智能遥控器。

| 场景 | 按键 | 效果 |
| --- | --- | --- |
| 选台 | **上 / 下** | 在频道列表里移动高亮（蓝框很大，看得清） |
| 收看 | **确认 / OK** | 播放当前频道 |
| 直播中换台 | **上 / 下** | 直接切到上一个 / 下一个频道，无需退回列表 |
| 按号找台 | **数字 0–9** | 输入台号后自动跳转并播放（例如先按 `1` `2` 再等一下） |
| 回到列表 | **返回** | 从播放页回到频道列表（不会一按就退出到空白桌面） |

额外体验（老人无感，后台帮忙）：

- **开机自动登录**：账号写在系统属性里，打开电视就能进直播，不用记服务器和密码
- **自动续播上次频道**：可配置；进应用后先回到上次在看的台
- **断流自动重连**：直播偶尔卡住会自行切回当前频道，尽量不回到列表发呆
- **故障看得懂**：网络或服务器不通时，用「电视 → 路由器 → 服务器」图示说明哪里出问题
- **常亮、少打扰**：关闭应用内屏保；作为启动器时避免误退导致黑屏

### 家人 / 装机人员怎么配置

服务器地址与账号通过 Android 系统属性下发（**release 包内不写死密码**）。有 `adb root` 时例如：

```bash
adb shell setprop persist.sys.jellyfin.server https://example.com:8096
adb shell setprop persist.sys.jellyfin.user grandpa
adb shell setprop persist.sys.jellyfin.password 'secret'
adb shell setprop persist.sys.jellyfin.autoplay true
```

然后把本应用设为默认桌面（HOME）。完整属性说明、ROM 预置与调试回落见 [`tools/provisioning/README.md`](tools/provisioning/README.md)。

## Building

The app uses Gradle and requires the Android SDK. We recommend using Android Studio, which includes all required dependencies, for
development and building. For manual building without Android Studio make sure a compatible JDK and Android SDK are installed and in your
PATH, then use the Gradle wrapper (`./gradlew`) to build the project with the `assembleDebug` Gradle task to generate an apk file:

```shell
./gradlew assembleDebug
```

The task will create an APK file in the `/app/build/outputs/apk/debug` directory. This APK file uses a different app-id from our stable
builds and can be manually installed to your device.

## Branching

The `master` branch is the primary development branch and the target for all pull requests. It is **unstable** and may contain breaking
changes or unresolved bugs. For production deployments and forks, always use the latest `release-x.y.z` branch. Do not base production work
or long-lived forks on `master`.

Release branches are created at the start of a beta cycle and are kept up to date with each published release. Maintainers will cherry-pick
selected changes into release branches as needed for backports. These branches are reused for subsequent patch releases.

## Translating

Translations can be improved very easily from our [Weblate](https://translate.jellyfin.org/projects/jellyfin-android/jellyfin-androidtv)
instance. Look through the following graphic to see if your native language could use some work! We cannot accept changes to translation
files via pull requests.

<p align="center">
<a href="https://translate.jellyfin.org/engage/jellyfin-android/">
<img alt="Detailed Translation Status" src="https://translate.jellyfin.org/widgets/jellyfin-android/-/jellyfin-androidtv/multi-auto.svg"/>
</a>
</p>
