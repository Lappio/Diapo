<div align="center">

![SlideShow banner](./assets/banner.jpg)

# SlideShow

**基于 Java 25（Swing + Java2D）与规范 MVC 分层架构打造的零运行时依赖桌面幻灯片制作与放映软件。**

[English](https://github.com/Lappio/SlideShow) · **简体中文**

[![License: MIT](https://img.shields.io/badge/License-MIT-emerald.svg)](./LICENSE)
[![Java 25](https://img.shields.io/badge/Java-25-2563EB.svg)](https://openjdk.org/)
[![Runtime Deps: 0](https://img.shields.io/badge/运行时依赖-0-0EA5E9.svg)](./pom.xml)
[![Tests: 72 Passing](https://img.shields.io/badge/JUnit%205-72%20通过-16A34A.svg)](#开发与测试)
[![Co-Created with Antigravity](https://img.shields.io/badge/Co--Created%20with-Antigravity-6366F1.svg)](#共创与致谢)

*无需任何第三方 GUI 框架或外部运行时库，只要安装 JDK 25 即可创作、编辑、保存、导出并全屏放映多页演示文稿。*
*内置统一渲染引擎、基于单调状态 ID 的精确撤销/重做栈、中英文内联排版以及防 XXE / ZIP 炸弹的 `.ssp` 原子存储协议。*

</div>

---

## 为什么做这个项目？

许多传统桌面绘图/演示软件容易将领域模型、渲染绘制与 Swing 界面状态耦合在一起，导致缩放错位、拖拽脏数据、撤销状态漂移和文件损坏等问题。**SlideShow** 严格按照软件工程规范，仅使用 JDK 25 原生模块（`java.base`、`java.desktop`、`java.xml`）构建了一套架构清晰、可测试、高可靠的幻灯片工作室：

- **运行时零外部依赖**：Maven 仅在 `<scope>test</scope>` 引入 JUnit 5，打包后的独立可执行 JAR 开箱即用。
- **四端统一渲染管线**：编辑画布、左侧缩略图、全屏放映与 1920×1080 PNG 导出全部复用同一个 `SlideRenderer` 与 `960 × 540` 16:9 逻辑画布。
- **工程级可靠性设计**：`DragSession` 拖拽临时预览杜绝模型污染；单调递增状态 ID 精准维护撤销分支与异步保存脏标记；`.ssp` 工程包内置原子落盘与多项安全防护。

---

## 架构总览

采用 **MVC + 独立渲染层 / 几何层 / 编辑会话层** 清晰分层架构，领域模型层零 `javax.swing` 与 `Graphics2D` 依赖：

```mermaid
flowchart TD
    subgraph View["视图层 (com.slideshow.view)"]
        MF["MainFrame (JSplitPane 三栏工作区)"]
        ACT["ActionRegistry / 菜单栏 / 工具栏"]
        SL["SlideListPanel (缓存缩略图栏)"]
        SC["SlideCanvasPanel + EditorOverlayRenderer"]
        PI["PropertyInspectorPanel (动态属性检查器)"]
        FP["FullScreenPlayerFrame (全屏放映)"]
    end

    subgraph Control["控制与命令层"]
        AC["AppController (EDT + SwingWorker)"]
        CT["CanvasTool 交互状态机"]
        CM["CommandManager (单调状态 ID 历史栈)"]
    end

    subgraph Editor["编辑器会话层 (com.slideshow.editor)"]
        DS["DocumentSession 文档会话"]
        SEL["SelectionModel 选中与缩放状态"]
        DRG["DragSession 拖拽临时预览"]
        CLP["ClipboardModel 剪贴板"]
    end

    subgraph RenderGeo["统一渲染与几何层"]
        SR["SlideRenderer (文本 / 图形 / 图片)"]
        VT["ViewportTransform / HitTester / ResizeCalculator"]
    end

    subgraph Model["纯领域模型层 (com.slideshow.model)"]
        PR["Presentation -> Slide -> SlideElement"]
        MS["MediaStore (SHA-256 去重资源池)"]
    end

    subgraph IO["安全持久化与导出层 (com.slideshow.io)"]
        SSP["SspZipXmlStorage (.ssp 安全读写 + 原子保存)"]
        PNG["PngExporter (1920x1080 导出)"]
    end

    View -->|"Action / 鼠标键盘事件"| Control
    Control -->|"会话与拖拽预览"| Editor
    Control -->|"执行可逆 Command"| Model
    Control -->|"后台快照异步 IO"| IO
    View -->|"统一绘制"| RenderGeo
    IO -->|"PNG 导出复用"| SR
    IO -->|"安全序列化 / 反序列化"| Model
    RenderGeo -->|"只读访问模型"| Model
    Model -.->|"Observer 通知"| View
    Editor -.->|"会话变更通知"| View
```

### 包职责与设计模式

| 包路径 | 职责说明 | 核心类 |
| :--- | :--- | :--- |
| `com.slideshow.model` | 纯领域数据与媒体资源池（零 Swing / Graphics2D 依赖） | `Presentation`, `Slide`, `TextElement`, `ShapeElement`, `LineElement`, `ImageElement`, `MediaStore`, `ElementFactory` |
| `com.slideshow.geometry` | `960×540` 逻辑/屏幕坐标变换、固定屏幕容差命中与缩放计算 | `ViewportTransform`, `HitTester`, `ResizeHandle`, `ResizeCalculator` |
| `com.slideshow.render` | 统一 Java2D 渲染引擎（编辑/缩略图/放映/导出共用） | `SlideRenderer`, `RenderContext`, `TextRenderer`, `ShapeRenderer`, `ImageRenderer`, `EditorOverlayRenderer` |
| `com.slideshow.editor` | 文档会话、选中状态、拖拽临时预览与剪贴板 | `DocumentSession`, `SelectionModel`, `DragSession`, `ClipboardModel` |
| `com.slideshow.command` | 可组合的可逆编辑命令与单调状态 ID 撤销/重做栈 | `Command`, `CommandManager`, 各类增删改移缩命令 |
| `com.slideshow.controller` | 画布工具状态机与应用协调器（EDT / `SwingWorker`） | `AppController`, `CanvasTool`, `SelectTool`, `DrawShapeTool`, `InsertTextTool` |
| `com.slideshow.io` | `.ssp` 安全持久化与高分辨率 PNG 导出 | `PresentationStorage`, `SspZipXmlStorage`, `StorageException`, `PngExporter` |
| `com.slideshow.view` | PowerPoint 风格三栏 Swing 界面与全屏放映窗口 | `MainFrame`, `ActionRegistry`, `SlideCanvasPanel`, `SlideListPanel`, `PropertyInspectorPanel`, `FullScreenPlayerFrame` |

**应用的设计模式**：**MVC**（整体分层）、**Command**（全操作撤销/重做与状态 ID 精确脏标记）、**State**（画布鼠标工具状态机）、**Observer**（画布/缩略图/属性栏/工具栏联动刷新）、**Strategy**（`PresentationStorage` 存储接口）、**Prototype**（`snapshotCopy()` 保留 ID 快照 vs `duplicateWithNewId()` 克隆）、**Simple Factory**（`ElementFactory`）。

---

## 核心功能

### 开始界面

不带文件参数启动，可新建空白文稿、选择七套可编辑模板，或打开最近使用的 `.ssp` 文件。点星标可收藏，按 **Ctrl+F**（macOS 为 **⌘F**）可按文件名或目录搜索。历史记录保存在本机 `~/.slideshow/recent.properties`，从列表移除不会删除原文件。

编辑时点击工具栏左侧的「开始」即可回到首页。点「返回编辑」可继续操作，当前文稿和撤销记录都会保留。通过命令行传入文件路径仍会直接打开文稿。

![SlideShow 开始界面](./assets/start-screen.png)

### 幻灯片制作与编辑
- **自动保存与恢复**：每 30 秒将未保存的修改（含正在输入的文字）写入 `~/.slideshow/recovery/` 下的独立副本，不覆盖原稿。异常退出后，不带文件参数启动，选择「恢复」，再另存为。正常保存或明确放弃修改后清理对应副本。
- **多选操作**：从空白处拖动，框选与选框相交的元素。整体移动、微调、粘贴、删除均可一次撤销。复制图片后可跨文稿粘贴。
- **智能对齐**：拖动单个元素或整个选区时，靠近页面或其他元素的边缘、中心线（4 屏幕像素内）自动吸附。粉色参考线仅在编辑时显示。右侧属性栏提供相对选区的六种对齐方式。
- **多页面管理**：始终保证至少保留 1 页幻灯片；支持新建空白页（`Ctrl+M`）、复制页面、删除页面（末页保护）、上下排序与自定义背景色，左侧实时缓存缩略图导航。
- **富样式文本与内联编辑**：支持点击/拖拽插入文本框，双击进入 `JTextArea` 内联编辑（`Ctrl+Enter` 或失焦提交，`Esc` 取消且不污染历史；编辑期快捷键与画布完全隔离）。基于 Java2D `AttributedString` + `LineBreakMeasurer` + `TextLayout` 实现中英文混排折行与多行 `\n` 段落，支持字体、字号（`12–96`）、颜色、**5 种文字风格**（常规/加粗/斜体/下划线/删除线）以及左/中/右对齐。
- **基本图形与独立直线**：交互式拖拽预览绘制**矩形、正圆（1:1 约束）、椭圆与直线**；独立设置填充色（含无填充透明）、边框色（含无边框）、边框线宽（`1–12`）与 **4 种边框线型**（实线 `SOLID` / 虚线 `DASHED` / 点线 `DOTTED` / 点划线 `DASH_DOT`）。
- **嵌入式图片管理**：支持导入 PNG / JPG / GIF（首帧）/ BMP；`MediaStore` 按 **SHA-256** 内容哈希自动去重，限制最大解码像素 `4096 × 4096`，删除图片后暂存资源以保障撤销即时还原，保存 `.ssp` 时自动回收未引用的孤儿资源。
- **精准选取、缩放与图层管理**：采用 `6.0 / zoomScale` 恒定屏幕像素容差命中细线与斜线；支持 8 控制点盒状缩放与直线 2 端点拖拽（反向翻转、最小尺寸约束、按住 `Shift` 锁定图片原始宽高比）；支持置顶/上移/下移/置底、复制粘贴、方向键微调、对齐网格与 `25%–250%` 缩放。

### 全屏放映与高清导出
- **全屏播放（`F5` / `Shift+F5`）**：纯黑 16:9 居中无失真展示，支持键盘/鼠标翻页、右键跳转菜单、首尾页边界提示与鼠标静止自动隐藏的半透明底部控制条。
- **PNG 导出**：一键导出当前页或全部页面为 `1920 × 1080` 高清 PNG，不含选中框、参考线与网格。批量导出遇到同名文件时可选择全部覆盖、跳过或取消。

---

## 快速开始

### 方式一：直接发给你的 AI Agent（推荐）

把下面这段提示词直接复制发给 **Antigravity**、**Claude Code** 或 **Codex**，即可自动完成克隆、测试、打包与运行：

```text
请帮我从 https://github.com/Lappio/SlideShow 安装并运行 SlideShow：
1. 克隆仓库（如已存在则拉取更新），确认本机已安装 JDK 25 与 Maven 3.9+，运行 `mvn test` 验证全部 72 项 JUnit 5 测试通过并执行 `mvn package` 打包可执行 JAR；
2. 修改任何本机全局环境或配置前，先向我展示变更预览并征得确认；
3. 构建验证完成后，使用自带示例 `samples/demo.ssp` 启动程序或给出直接运行命令。
```

### 方式二：直接下载 Release 可执行 JAR（最快捷）

1. 确认本机已安装 **JDK 25**（命令行运行 `java -version` 查看）。
2. 前往 [GitHub Releases](https://github.com/Lappio/SlideShow/releases) 下载 `slideshow-1.0.0.jar`（以及可选的 `demo.ssp` 示例文件）。
3. 命令行直接启动：

```bash
# 打开开始界面
java -jar slideshow-1.0.0.jar

# 直接打开自带的 3 页演示示例
java -jar slideshow-1.0.0.jar demo.ssp
```

### 方式三：从源码构建运行

**环境要求**：JDK 25 + Apache Maven 3.9+

```bash
git clone https://github.com/Lappio/SlideShow.git
cd SlideShow

# 运行全部 72 项 JUnit 5 自动化测试
mvn test

# 打包独立可执行 JAR -> target/slideshow-1.0.0.jar
mvn package

# 打开开始界面和模板库
java -jar target/slideshow-1.0.0.jar

# 或直接加载 3 页内置演示文稿
java -jar target/slideshow-1.0.0.jar samples/demo.ssp
```

---

## 快捷键一览

### 编辑模式
| 快捷键 | 功能 |
| :--- | :--- |
| `Ctrl+N` / `Ctrl+O` / `Ctrl+S` | 新建 / 打开 / 保存 `.ssp` 演示文稿 |
| `Ctrl+M` | 在当前页后新建空白幻灯片 |
| `Ctrl+Z` / `Ctrl+Y` | 撤销 / 重做（动态显示操作名称） |
| `Shift + 单击` / `Shift + 框选` | 增减单个元素 / 追加框选 |
| `Ctrl+A`（macOS 为 `⌘A`） | 在画布中全选当前页元素 |
| `Alt + 拖动`（macOS 为 `Option`） | 临时关闭吸附 |
| `Ctrl+C` / `Ctrl+V` / `Delete` | 复制 / 粘贴 / 删除选中图元 |
| `方向键` / `Shift + 方向键` | 微调选中图元 `1` / `10` 逻辑单位 |
| `Shift + 拖拽图片控制点` | 锁定原始宽高比缩放图片 |
| `双击文本框` | 进入内联编辑（`Ctrl+Enter` 或失焦提交，`Esc` 取消） |
| `Esc` | 取消拖拽预览、取消内联编辑或切回选择工具 |
| `F5` / `Shift+F5` | 从第一页 / 从当前页开始全屏放映 |

### 全屏放映模式
| 操作 / 快捷键 | 功能 |
| :--- | :--- |
| `→` / `↓` / `Space` / `Enter` / `PageDown` / `鼠标左键` | 下一页 |
| `←` / `↑` / `PageUp` | 上一页 |
| `Home` / `End` | 跳转至首页 / 尾页 |
| `鼠标右键` | 打开上下文菜单（上/下一页、跳转到指定页、退出） |
| `Esc` | 退出全屏放映 |

---

## `.ssp` 文件格式与安全机制

`.ssp` 为标准 UTF-8 ZIP 归档包：

```text
deck.ssp (ZIP)
├── presentation.xml          # 1.0 版本元数据、960x540 画布尺寸、页面与图元属性
└── media/
    └── <sha256前16位>.png     # 仅打包被引用的去重内嵌图片资源
```

**可靠性与安全防护**：
- **原子保存**：先写入同目录 `.tmp` 临时文件并关闭流，再执行 `ATOMIC_MOVE`（自动降级 `REPLACE_EXISTING`）替换目标文件；失败自动清理 `.tmp` 且完好保留原文件。
- **防 XXE 注入**：启用 `XMLConstants.FEATURE_SECURE_PROCESSING`，禁止 `DOCTYPE` 声明并禁用外部 DTD/Schema 访问。
- **防 ZIP 炸弹与路径穿越**：纯内存流式解包不落盘；仅白名单允许 `presentation.xml` 与单层 `media/*`，拦截 `..`/盘符/绝对路径；限制条目数 ≤ `500`、单文件解压 ≤ `20 MiB`、总解压 ≤ `100 MiB`。保存时在替换原文件前执行同样的检查，最多可嵌入 499 张不同图片，另一个条目留给 XML。
- **容错降级**：校验格式主版本与有限非负坐标；缺失图片资源时给出非致命告警并在画布渲染清晰占位图而不崩溃。

---

## 常见问题

- **终端提示找不到 `mvn`**：请安装 [Apache Maven 3.9+](https://maven.apache.org/download.cgi) 并将其 `bin` 目录加入系统 `PATH`，或直接在 IntelliJ IDEA / Eclipse / VS Code 中打开 `pom.xml` 使用 IDE 内置 Maven 运行。
- **提示 Java 版本不兼容**：本项目使用 `--release 25` 编译，请确认 `java -version` 输出为 **JDK 25**。
- **跨平台字体缺失**：若在 Linux / macOS 上打开包含 Windows 字体（如 `Microsoft YaHei`）的 `.ssp` 文件，`TextRenderer` 会自动回退至逻辑字体 `SansSerif` 保证正常渲染不报错。

---

## 开发与测试

执行 `mvn test` 可一键运行 **13 个 JUnit 5 测试类、共 72 项自动化测试**：

| 测试类 | 用例数 | 覆盖重点 |
| :--- | :---: | :--- |
| `ModelGeometryTest` | 14 | 坐标正反变换、屏幕容差直线命中、反向拖拽、比例锁定、深拷贝语义、末页保护 |
| `StartScreenTest` | 5 | 模板读写、历史记录、收藏、搜索、文稿恢复、返回编辑 |
| `EditorStabilityTest` | 8 | 保存队列、加载期间编辑、恢复副本、图片跨文稿粘贴、ZIP 限制与批量导出冲突 |
| `CommandHistoryTest` | 11 | 多选与吸附、合并刷新与失败回滚、批量操作撤销/重做、状态 ID 分支脏标记、异步 `markSaved(oldStateId)`、取消拖拽 |
| `SspSecurityTest` | 6 | 损坏 ZIP、XXE/DTD 拦截、路径穿越（`../`）、ZIP 炸弹上限、非法版本与缺失图片告警 |
| `TextLayoutRenderTest` | 7 | 编辑与缩放后的排版缓存一致性、中英文折行、空/超长文本、多行 `\n`、5 种文字风格、缺失字体回退 |
| `FullScreenPlayerTest` | 4 | 首尾页边界、黑底 16:9 居中渲染、实机 EDT 导航、`samples/demo.ssp` 零告警加载 |
| `MediaStoreLifecycleTest` | 4 | SHA-256 去重、删除后撤销保留、孤儿资源回收、超大像素上限拦截 |
| `RenderCacheTest` | 1 | 缓存命中、最久未使用项淘汰与失效处理 |
| `RenderConsistencyTest` | 3 | 缩略图/编辑/全屏/导出统一渲染一致性验证 |
| `SspStorageTest` | 3 | 多页 `.ssp` 往返完整性、原子覆盖保护、孤儿资源剔除 |
| `UiIntegrationTest` | 4 | `AppController` 流程、三栏布局与属性检查器切换、内联编辑快捷键隔离、底栏不裁剪、千页侧栏增量更新 |
| `PngExportTest` | 2 | 单页与全页 PNG 高清导出尺寸与图像内容校验 |

### 目录结构

```text
SlideShow/
├── pom.xml                         # Maven 构建配置（JDK 25、JUnit 5 test 作用域、可执行 JAR）
├── LICENSE                         # MIT 开源协议
├── README.md / README_ZH.md        # 中英双语项目文档
├── assets/                         # 项目宣传横幅与界面截图
├── samples/demo.ssp                # 内置 3 页演示文稿示例
└── src/
    ├── main/java/com/slideshow/
    │   ├── Main.java               # EDT 程序入口
    │   ├── model/                  # 纯领域模型与 MediaStore
    │   ├── geometry/               # ViewportTransform、HitTester、ResizeCalculator
    │   ├── render/                 # 统一渲染引擎与 EditorOverlayRenderer
    │   ├── editor/                 # DocumentSession、SelectionModel、DragSession、ClipboardModel
    │   ├── command/                # CommandManager 与 可组合的可逆命令
    │   ├── controller/             # AppController 与 CanvasTool 状态机
    │   ├── io/                     # SspZipXmlStorage 与 PngExporter
    │   └── view/                   # Swing 三栏编辑器与 FullScreenPlayerFrame
    └── test/java/com/slideshow/    # 13 个 JUnit 5 测试类（72 项测试）
```

---

## 共创与致谢

- **作者与架构**：[@Lappio](https://github.com/Lappio)
- **AI 共创者**：**Antigravity** —— 协作参与软件架构设计、多智能体并行实现、安全加固、JUnit 5 测试套件与中英双语文档编写。

---

## 开源协议

本项目基于 [MIT License](./LICENSE) 开源发布。
