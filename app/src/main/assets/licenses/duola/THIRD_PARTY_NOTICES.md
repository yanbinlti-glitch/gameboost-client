# 第三方来源与许可

- `internal/kcp`：来源于 xtaci/kcp-go v5.7.2 的状态机及依赖子集，MIT；保留目录内 LICENSE 和原始文件声明，本地修改延续初始来源中的调整。
- Go模块依赖由go.mod/go.sum记录：golang.org/x/sys，以及用于Android构建工具链的x/mobile、x/mod、x/sync、x/tools；这些模块保留各自上游许可，不能用本项目MIT替代其声明。分发包含第三方代码的二进制时应一并整理相应许可。
- 其余初始源码从维护者的GameBoost传输模块提取；路径与源文件哈希见docs/ORIGIN.json。测试中的固定密钥与地址是原有测试夹具，不是生产凭据。

上述Go模块的LICENSE/PATENTS原文同时存放在third_party/，版本与初始go.mod一致。升级依赖时同步更新。
