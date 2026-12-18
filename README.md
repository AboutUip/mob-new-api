# MNewAPI

Android 客户端，用来登录 new-api 站点并查看仪表盘、任务、兑换码、全站用户和钱包。

包名是 `com.kite.mnewapi`。当前版本是 `1.0.0`。

## 环境

- JDK 21
- Android SDK，`compileSdk` 36
- Android Gradle 插件 9.5.3，Gradle 9.6.0

SDK 路径写在 `client/local.properties` 的 `sdk.dir`。这个文件只留在本机。

## 构建

在 `client` 目录执行：

```powershell
.\gradlew.bat :app:assembleRelease
```

发行包会压缩代码和资源，并用本机密钥签名。输出在 `client/app/build/outputs/apk/release/`。对外发布的文件名是 `MNewAPI-Release-V1.0.0.apk`。

## 签名

密钥和密码不入库。

1. 把密钥库放到 `client/keystore/mnewapi-release.jks`。
2. 复制 `client/keystore/keystore.properties.example` 为 `client/keystore/keystore.properties`。
3. 填上密钥库密码、别名和密钥密码。

没有这份配置时，发行构建不会附带签名。

## 接口说明

登录、任务、用户和兑换码的接口记在 [docs/new-api.md](docs/new-api.md)。
