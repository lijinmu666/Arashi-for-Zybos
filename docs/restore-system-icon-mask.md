# 恢复系统图标遮罩

独立桌面作用域开关，默认关闭。启用、关闭或切换 iOS 桌面样式后重启桌面。iOS 桌面样式优先；系统框架全局遮罩功能保持独立。

动态定位不依赖混淆类名，也不引入额外原生库。扫描 APK DEX，要求 DrawableWrapper 的构造、圆角/贝塞尔路径及 Canvas 裁剪特征和上游图标工厂（仍使用 AdaptiveIconDrawable.getIconMask）共同成立；图标提供器需有 config_icon_mask 资源查询和唯一的状态字符串方法。找不到或出现歧义时不安装 Hook。仅跳过厂商外层裁剪，保留原图层绘制。通过原生图标状态字符串触发缓存刷新，不删除桌面数据。

静态样本：P20 7.13.0 (Android 12) -> d8.a0、d8.z.c；9.1.2 (Android 14) -> b8.s0、b8.r0.b。真实 Java 定位器已在这两份 APK 上运行并验证混合输入拒绝。厂商 Dock 等独立绘制入口不在本次保证范围；未做真机渲染验证，旧缓存是否全部刷新需要实际检查。

样本回归：python tests/check_launcher_system_mask.py a12.apk a14.apk
