# Kiosk 自动登录配置（系统属性）

Kiosk 版本的自动登录信息全部来自 Android 系统属性，APK 里不打包任何服务器地址或密码。

## 属性列表

| 属性 | 必填 | 说明 |
| --- | --- | --- |
| `persist.sys.jellyfin.server` | 是 | Jellyfin 服务器地址，例如 `http://192.168.1.10:8096` |
| `persist.sys.jellyfin.user` | 是 | 登录用户名 |
| `persist.sys.jellyfin.password` | 否 | 登录密码，用户无密码时留空即可 |
| `persist.sys.jellyfin.autoplay` | 否 | `true`（默认）时开机自动续播上次频道，`false` 时停在频道列表 |
| `persist.sys.jellyfin.channel` | 否 | 首次启动时的默认台号 |

每个键会按以下前缀顺序查找，第一个有值的生效：

1. `persist.sys.jellyfin.` — 出厂预置或售后维护时用 `setprop` 写入，重启后保留
2. `persist.jellyfin.`
3. `ro.jellyfin.` — 定制 ROM 在 `build.prop` / `PRODUCT_PROPERTY_OVERRIDES` 里编进固件

## 设置方式

有 root 或 adb root 权限的机器：

```bash
adb shell setprop persist.sys.jellyfin.server http://192.168.1.10:8096
adb shell setprop persist.sys.jellyfin.user grandpa
adb shell setprop persist.sys.jellyfin.password 'secret'
adb shell setprop persist.sys.jellyfin.autoplay true
```

定制 ROM 直接写进固件（推荐，用户无法误改）：

```makefile
PRODUCT_PROPERTY_OVERRIDES += \
    ro.jellyfin.server=http://192.168.1.10:8096 \
    ro.jellyfin.user=grandpa \
    ro.jellyfin.password=secret
```

设置完后重启 app 生效（属性只在启动时读一次）。

## 开发期回落

`persist.sys.*` 在 user 版固件上通常不允许 adb shell 写入。开发调试时可以在项目根目录的
`local.properties` 里填：

```properties
kiosk.server=http://192.168.1.10:8096
kiosk.user=grandpa
kiosk.password=secret
```

这些值只会编进 **debug** 版 BuildConfig，且仅在系统属性缺失时才使用；release 版这三个字段恒为空。

## 安全提示

系统属性对设备上所有 app 可读，`adb shell getprop` 也能直接看到密码。建议在 Jellyfin
服务器上单独建一个只有直播权限的账号给这台设备用，不要复用管理员账号。
