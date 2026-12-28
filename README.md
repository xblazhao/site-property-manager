# 后勤物业管理系统

[Site Property Manager](https://github.com/xblazhao/site-property-manager) 是面向**建筑施工项目**的后勤物业管理系统。项目部用它记录食堂和超市采购、人员考勤、供应商结算和日常收支，分公司和公司通过同一套台账跟踪审批进度、应收欠款和各项目的经营情况。

例如，财务人员收到一笔食堂货款申请时，可以查到对应的收货单、实收金额、已付金额和审批记录。项目负责人也可以按月份查看食堂收入、成本、库存和可分配利润。

## v1.2.1 · 外观检查更新

本次修正了侧栏箭头倾斜、考勤日期和台账表头显示不全的问题。切换项目或取消收货单勾选时，表单会清除不再适用的关联信息，避免把上一次选择的金额或账户带入新单据。

![系统管理菜单箭头修正前后对比，右侧为局部放大](docs/images/sidebar-chevron.png)

查看[发布说明](RELEASE.md)了解完整改动、验证范围和升级步骤。已有部署请同时更新后端 JAR 和前端 `web/` 目录，本版没有新增数据库迁移。

## 使用场景

| 工作阶段 | 业务问题 | 在系统中怎么做 |
| --- | --- | --- |
| 项目进场 | 新工地需要哪些后勤服务，谁负责审批？ | 创建项目档案，登记工期、规模和供应商，配置岗位及审批人员，编制专项策划方案 |
| 日常运营 | 食堂到货数量是否与订单一致，工勤人员是否出勤？ | 核对采购单并登记实收数量、价格和照片，通过考勤、补卡和请假记录核对出勤 |
| 月末对账 | 哪些货款尚未付清，哪些分包费用还没收齐？ | 按供应商查询收货和付款记录，按分包单位核对临建、水电、卫生等费用，导出明细对账 |
| 多项目经营分析 | 各分公司的经营结果有何差异，哪些项目需要跟进？ | 在公司、分公司和项目三级看板中选择期间和运营模式，比较经营收支、账户余额及降本情况 |
| 项目完工 | 项目如何结算利润，付款依据和合同在哪里？ | 填报完工项目利润分配表，核对费用和分配比例，通过审批历史、合同台账和资料库追溯单据 |

### 谁在使用

| 使用人员 | 日常工作 |
| --- | --- |
| 项目后勤人员 | 维护供应商和人员档案，登记采购、收货、盘点、考勤和营收，提交付款申请 |
| 项目负责人和审批人 | 在待办中心核对单据与附件，审批或驳回申请，回查历次处理意见 |
| 财务和商务人员 | 核对共管账户、物资款、工资和其他支出，跟踪分包费用收缴及合同履行 |
| 分公司和公司管理人员 | 按期间、分公司、项目和运营模式查看经营看板，比较收入、成本及降本情况 |
| 系统管理员 | 维护组织、账号、角色和岗位，设置可见模块、项目范围及审批流程 |

### 一笔食堂采购如何结算

1. **登记采购。** 在「物业运营 → 采购管理 → 采购收货」中选择项目和供应商，录入物资名称、数量、单价，上传单据并提交。
2. **审批和收货。** 审批人在「待办中心」处理申请。通过后，收货人员逐项核对实收数量和价格，确认收货。
3. **申请付款。** 选择同一项目、同一供应商的已收货订单，点击「结算」。系统把订单带入物资付款单，校验未付余额和月度限额。
4. **核对账款。** 最终审批通过后，系统更新订单累计付款额和关联共管账户余额。财务人员可另行上传支付凭证，原申请附件保持不变。
5. **查看汇总。** 在「物业运营 → 运营汇总」查看采购、收货和付款统计，或导出 Excel 对账。

系统记录付款审批、台账和凭证。实际银行转账仍由财务人员在支付渠道办理。

## 功能模块

| 模块 | 支持的工作 |
| --- | --- |
| 项目与资源 | 建立公司、分公司和项目档案，维护合同金额、工期、进场日期、打卡坐标和项目供应商关系 |
| 人员与品质 | 登记工勤人员和工人信息，处理补卡、请假和考勤统计，维护红黑榜、满意度调查及考核明细 |
| 策划管理 | 填写物业运营招标测算表和专项方案，分项记录物业运营、分包费用、CI 与安保策划 |
| 物业运营 | 管理共管账户、工资、水电、垃圾清运、杂项费用、收银数据、食堂与超市经营明细及完工项目利润分配 |
| 分包管理 | 分别记录临建、水、电、卫生和空调使用费的应收、实收和欠缴金额 |
| CI 与安保 | 记录现场企业形象标识（CI）和安保服务的成本、结算、付款及降本情况 |
| 合同与资料 | 管理物业、CI、安保合同及目标责任书，按项目和角色控制资料查看与下载 |
| 审批与报表 | 查看待办、已办和审批历史，配置流程版本，查询公司、分公司、项目三级看板并导出报表 |

### 首次使用建议

管理员先在「系统管理 → 用户管理 → 组织机构」建立公司和分公司，再到「项目管理」新增项目。随后创建账号和角色，在「权限设置」中勾选模块，最后通过「岗位管理」把账号和角色绑定到任职组织。

每个岗位决定对应模块可访问的项目范围。新账号未分配岗位时可进入待办中心。配置审批角色前，先确认该角色有对应模块权限，且目标项目有可用的审批人员。已提交的单据沿用提交时的流程规则。

## 部署所需技术栈

浏览器访问 Java 应用，应用通过同一个端口提供网页和 `/api/` 接口。业务数据保存在 MySQL，上传的附件保存在应用服务器的 `data/uploads/` 目录。

| 组件 | 版本或选型 | 部署时需要做什么 |
| --- | --- | --- |
| Java | JDK 17 或更高版本，内嵌 HTTP 服务 | 构建机和运行机都安装 JDK，确认 `java` 和 `javac` 可用。无需单独安装 Tomcat |
| 数据库 | MySQL 8.x | 准备业务库和专用账号，示例使用本机端口 `3306` |
| 构建工具 | Maven Wrapper，Maven 3.9.9 | 使用仓库中的 `mvnw.cmd` 或 `mvnw`，首次构建需联网下载 Maven 和依赖 |
| 后端依赖 | MySQL Connector/J、HikariCP、Flyway、Jackson | Maven 自动打包到可执行 JAR 中。Flyway 启动时自动建表和升级表结构 |
| 前端 | Vue 3、Element Plus、ECharts、Axios | 完整保留 `web/` 目录及其中的 `vendor/`。无需运行前端开发服务器或安装 Node.js |
| 可选工具 | Git、Node.js 18+、systemd | 分别用于克隆代码、运行前端逻辑测试、在 Linux 上管理服务 |

版本依据见 [pom.xml](pom.xml)、[Maven Wrapper 配置](.mvn/wrapper/maven-wrapper.properties)和[前端依赖清单](web/package.json)。

## 部署教程

**使用发布包**：从 [GitHub Releases](https://github.com/xblazhao/site-property-manager/releases) 下载 `site-property-manager-1.2.1.zip` 并解压。进入同时包含 `target/` 和 `web/` 的目录，直接从第 2 步开始。GitHub 自动生成的 `Source code` 压缩包不含可执行 JAR，需要执行第 1 步构建。

**从源码构建**：从第 1 步开始。准备好数据库后，本机体验按第 3 步启动，正式部署按第 4 步启动。两种方式都需要完成第 5 步的检查。

### 1. 获取代码并构建

先执行 `java -version` 和 `javac -version`，确认两者均为 17 或更高版本。已有源码可直接进入包含 `pom.xml` 的项目根目录，跳过克隆。

```bash
git clone https://github.com/xblazhao/site-property-manager.git
cd site-property-manager
```

按操作系统选择一条构建命令。

| 操作系统 | 在项目根目录执行 |
| --- | --- |
| Windows PowerShell | `.\mvnw.cmd verify` |
| Linux 或 macOS | `sh ./mvnw verify` |

看到 `BUILD SUCCESS` 后，确认生成了 `target/wuye-management.jar`。构建阶段的常规测试无需连接 MySQL。若只在构建机上打包，将 JAR 和完整的 `web/` 一同复制到运行机。

### 2. 准备 MySQL 数据库和账号

以下示例假设应用与 MySQL 在同一台机器上。使用数据库管理员账号登录 MySQL，将密码占位符换成独立的强密码后执行。**正式环境请先把下方的 `wuyedemo` 和 `wuye_demo_app` 分别替换为 `wuyeprod` 和 `wuye_prod_app`。**

```sql
CREATE DATABASE wuyedemo CHARACTER SET utf8mb4;
CREATE USER 'wuye_demo_app'@'127.0.0.1' IDENTIFIED BY '替换为数据库账号的强密码';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES
  ON `wuyedemo`.* TO 'wuye_demo_app'@'127.0.0.1';
```

这是新库的初始化示例，已有库无需重复创建。应用启动时会执行[版本化迁移脚本](src/main/resources/db/migration/)，无需手工逐个导入 SQL。若数据库在另一台主机上，请按应用服务器实际来源地址授权，并在 JDBC 地址中配置数据库主机和 TLS。

### 3. Windows 本地演示

在项目根目录打开 PowerShell。建议使用新终端。以下命令会提示输入第 2 步设置的 **MySQL 账号密码**，服务退出后会清除本次设置的环境变量。先确认工作目录中没有需要迁移的旧版 `data/wuye-data.bin`。

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/wuyedemo?serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false'
$env:DB_USERNAME = 'wuye_demo_app'
$env:DB_PASSWORD = (Get-Credential -UserName $env:DB_USERNAME -Message '输入 MySQL 密码').GetNetworkCredential().Password
$env:APP_INITIALIZE_DEMO = 'true'
try {
    java -jar target/wuye-management.jar 8080
} finally {
    Remove-Item Env:DB_URL, Env:DB_USERNAME, Env:DB_PASSWORD, Env:APP_INITIALIZE_DEMO -ErrorAction SilentlyContinue
}
```

保持终端运行，打开 [http://localhost:8080](http://localhost:8080)，输入下表中的**应用账号**和页面验证码。按 `Ctrl+C` 停止服务。配置文件已准备好时，也可用 `start.bat` 构建并启动，或用 `run.bat` 运行已有 JAR。

| 演示身份 | 账号 | 密码 |
| --- | --- | --- |
| 管理员 | `manager` | `123456` |
| 普通用户 | `user` | `123456` |

> 应用默认监听 `0.0.0.0`。请用防火墙限制演示端口的访问范围。演示账号只在新演示库初始化时创建，切换启动参数不会清除已有数据或重置账号。正式环境请使用独立的新库。

### 4. Linux 正式部署

以下示例使用安装了 JDK 17+ 和 systemd 的 Linux 服务器。假设已在服务器的项目根目录完成构建，MySQL 正式库已按第 2 步创建。若使用单独的构建机，请将发布文件复制到相同目录结构。

**准备运行目录。** 首次部署时创建专用系统用户，应用只需对数据目录有写权限。

```bash
sudo useradd --system --user-group --home-dir /opt/wuye --shell /usr/sbin/nologin wuye
sudo install -d -m 755 /opt/wuye
sudo install -d -o wuye -g wuye -m 750 /opt/wuye/data /opt/wuye/data/uploads
sudo install -m 644 target/wuye-management.jar /opt/wuye/wuye-management.jar
sudo cp -R web /opt/wuye/
command -v java
```

**设置运行参数。** 执行 `sudoedit /etc/wuye.env`，写入以下内容。两个密码应分别设置，管理员初始密码至少 12 位。连接示例仅适用于同机回环地址。

```ini
DB_URL="jdbc:mysql://127.0.0.1:3306/wuyeprod?serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false"
DB_USERNAME=wuye_prod_app
DB_PASSWORD="替换为正式库密码"
APP_INITIALIZE_DEMO=false
APP_BOOTSTRAP_ADMIN_PASSWORD="替换为独立的管理员初始密码"
```

执行 `sudo chmod 600 /etc/wuye.env` 限制读取权限。执行 `sudoedit /etc/systemd/system/wuye.service` 创建服务文件。若 `command -v java` 返回其他路径，请相应调整 `ExecStart`。

```ini
[Unit]
Description=Site Property Manager
Wants=network-online.target
After=network-online.target

[Service]
User=wuye
Group=wuye
WorkingDirectory=/opt/wuye
EnvironmentFile=/etc/wuye.env
ExecStart=/usr/bin/java -jar /opt/wuye/wuye-management.jar 8080
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

**启动服务并设置开机自启。**

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now wuye
sudo systemctl status wuye --no-pager
sudo journalctl -u wuye -n 50 --no-pager
```

首次初始化正式空库会创建 `manager` 和系统角色，并停用迁移脚本带入的示例账号。完成第 5 步后，从 `/etc/wuye.env` 删除 `APP_BOOTSTRAP_ADMIN_PASSWORD` 一行，执行 `sudo systemctl restart wuye`，再用原密码登录确认数据已保留。

对外提供服务时，请通过 HTTPS 反向代理访问应用，限制对应用端口的直接访问，并仅允许应用主机连接 MySQL。

### 5. 验证部署

在运行机上另开终端，按系统选择健康检查命令。

| 环境 | 命令 |
| --- | --- |
| PowerShell | `Invoke-RestMethod http://127.0.0.1:8080/api/health` |
| Linux | `curl -fsS http://127.0.0.1:8080/api/health` |

1. 确认响应中的 `status` 为 `ok`，`database` 为 `MySQL`。
2. 打开登录页，确认系统标题、样式和验证码正常显示。远程部署时使用配置好的站点地址。
3. 登录 `manager`，确认「待办中心」和「系统管理」可以打开。演示环境可查看示例项目，正式环境按上文的首次使用建议建立组织和项目。

## 配置、升级与排查

### 配置优先级

同一项配置按环境变量、Java 系统属性、`config/application.properties`、内置默认值的顺序读取。也可复制[配置样例](config/application.properties.example)到 `config/application.properties` 后修改。该文件已被 Git 忽略，请妥善保管凭据。

| 环境变量 | 配置文件键 | 含义 |
| --- | --- | --- |
| `DB_URL` | `db.url` | JDBC 地址，内置默认库名为 `wuye` |
| `DB_USERNAME` / `DB_PASSWORD` | `db.username` / `db.password` | MySQL 连接账号和密码 |
| `DB_POOL_MAXIMUM_SIZE` | `db.pool.maximumSize` | 连接池最大连接数，默认 10 |
| `APP_INITIALIZE_DEMO` | `app.initializeDemo` | 首次初始化时是否写入演示数据，默认 `false` |
| `APP_BOOTSTRAP_ADMIN_PASSWORD` | `app.bootstrapAdminPassword` | 新正式库首次初始化时的管理员密码 |

HTTP 端口优先取 JAR 后的第一个参数，其次读取环境变量 `PORT`，默认使用 `8080`。例如 `java -jar target/wuye-management.jar 18080` 会启动在 18080 端口，访问地址和健康检查地址也要同步修改。

### 升级与备份

1. 停止应用写入，备份数据库、`data/uploads/` 和运行配置。Linux 示例中可执行 `sudo systemctl stop wuye`。
2. 在数据库副本上验证迁移，确认旧单据、附件和审批历史可用。首次初始化时若库中只有迁移样例且存在 `data/wuye-data.bin`，系统会优先导入旧文件，请提前核对工作目录。
3. 成套更新 JAR 和 `web/`，保留原数据目录和配置。重新启动后重复健康检查和登录验证。需要回退时应同时恢复匹配的应用版本、数据库和附件。

会话和业务数据快照保存在应用进程内。同一个业务库应由一个应用实例写入。

### 常见问题

| 现象 | 排查方法 |
| --- | --- |
| 找不到 `web` 或页面无样式 | 检查启动工作目录是否包含 `web/index.html` 和 `web/vendor/`。Linux 示例的工作目录为 `/opt/wuye` |
| 数据库连接失败或 `Access denied` | 核对 MySQL 服务、主机、端口、库名和账号允许连接的来源地址，检查环境变量是否覆盖了配置文件 |
| Flyway 迁移失败 | 查看日志中最先失败的迁移版本和数据库错误，检查建表、索引和外键权限。不要直接改写已经执行过的迁移脚本 |
| 提示缺少管理员初始密码 | 确认当前连接的是预期数据库。正式空库需要至少 12 位的初始密码，演示空库需显式开启演示模式 |
| 端口已被占用 | 修改命令末尾的端口。若修改 systemd 服务文件，执行 `sudo systemctl daemon-reload` 和 `sudo systemctl restart wuye` |

## 功能范围与数据口径

- **专项策划、招标测算和考核**支持明细录入。表头中的公式用于说明，测算结果、评分和名次由用户填写或导入。招标测算台账按已录入的月度数据汇总收入、成本和利润；各月系数不一致时，汇总行不显示单一系数。
- **外部数据**暂未接入天地图、云筑网供应商、工人信息和新发地价格同步。可在系统内手动维护，支持导入的台账可读取 XLSX 和 CSV。
- **汇总与审批**按源台账生成统计。增删或导入明细时需选择对应的源台账。审批按节点顺序执行，节点的“执行条件”字段用于说明。
- **财务口径**中，工资付款上限取录入值，合同按自然日分摊，食堂和超市按各自收支及库存估算可分配利润。年度录入保存为一张年度单据，查询范围覆盖完整年度时计入一次。正式使用前请用已核准的账目核对结果。

## 项目结构与测试

| 路径 | 内容 |
| --- | --- |
| [web/](web/) | 前端入口、页面组件、菜单、表单和台账配置 |
| [src/main/java/com/cscec/wuye/](src/main/java/com/cscec/wuye/) | 应用入口、HTTP 接口、业务规则、审批服务与数据访问 |
| [src/main/resources/db/migration/](src/main/resources/db/migration/) | 数据库迁移脚本 |
| [src/test/](src/test/) | Java 单元测试、MySQL 集成测试及前端逻辑测试 |

```powershell
.\mvnw.cmd verify
node --test src/test/web/ledger.test.cjs
```

前端逻辑测试需要 Node.js 18 或更高版本。MySQL 集成测试使用独立空库，运行方法见[回归测试说明](src/test/README.md)。

图标使用 [Font Awesome Free 6.7.2](web/vendor/fontawesome/LICENSE.txt)。
