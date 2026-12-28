# IZAWAMI COMPILER

## 说明

这是 2026 年 BUAA 编译原理课程实现的 SysY 编译器 IzawamiCP（中间代码：LLVM IR；目标代码：MIPS）。

## 提示

本仓库仅做归档用，您可通过此仓库了解到编译原理这门课的大致情况。请勿挪用其中代码，否则可能面临查重风险。

## 目录

```text
IzawamiCP
├── lib/
│   ├── libsysy/                  SysY 运行时库（C / LLVM）
│   └── mars-2026-BUAA.jar        MARS 2026 仿真器
├── scripts/
│   └── benchmark.py              性能基准与优化消融测试脚本
├── src/
│   ├── Compiler.java             编译器入口
│   ├── config.json               评测配置文件
│   ├── config/
│   │   └── CPConfig.java         分层与细粒度优化开关配置
│   ├── io/
│   │   └── FileIO.java           文件读写工具
│   ├── frontend/                 前端（词法、语法、语义、错误处理）
│   │   ├── FrontEnd.java
│   │   ├── lexer/                词法分析（Lexer / Token / TokenType）
│   │   ├── parser/               递归下降语法分析（Parser / TokenStream）
│   │   ├── ast/                  抽象语法树（block / decl / exp / func / stmt / token）
│   │   ├── semantic/             语义分析与类型推导（SemanticAnalyzer / ExpTypeResolver / TypeRules）
│   │   │   └── symbol/           符号表与作用域管理
│   │   └── error/                错误收集与排序输出
│   ├── midend/                   中端（LLVM IR 生成与优化）
│   │   ├── ir/                   IR 核心模型（instruction / type / value）
│   │   ├── builder/              IR 构建器（IRBuilder）
│   │   ├── generator/            AST → LLVM IR 生成（Expr / Stmt / Decl / Func / Print / ConstExpr / ControlFlow / ScalarOps）
│   │   │   └── binding/          符号到 IR 对象的绑定表
│   │   ├── runtime/              内建运行时函数声明（RuntimeLib）
│   │   ├── printer/              LLVM IR 输出（IRPrinter）
│   │   └── optimize/             中端优化（IROptimizer）
│   │       ├── analysis/         数据流与结构分析（CFG / DominatorTree / Loop / Alias / Effects / IV）
│   │       └── pass/             优化 Pass（Mem2Reg / SCCP / GVN / LICM / SimplifyCFG / DCE / Inline / Unroll / SR 等）
│   └── backend/                  后端（MIPS 目标代码生成与优化）
│       ├── BackEnd.java
│       ├── mips/                 MIPS 代码生成
│       │   ├── data/             数据段表示
│       │   ├── instruction/      指令与操作码定义
│       │   ├── operand/          寄存器、立即数、地址与标签
│       │   ├── layout/           栈帧布局与调用约定（FramePlanner）
│       │   ├── value/            值读写与窄化访问（MipsValueAccess）
│       │   ├── generator/        指令 / 函数 / 全局 / 运行时 / Phi 拷贝与块重排生成
│       │   └── printer/          MIPS 汇编输出（MipsPrinter）
│       └── optimize/             后端优化（MipsOptimizer / ConstArithmetic）
│           └── regalloc/         活跃变量分析与图着色寄存器分配
└── test/                         单元测试与回归测试
    ├── frontend/                 前端单元测试
    ├── midend/                   中端单元测试
    ├── backend/                  后端单元测试
    └── regression/               端到端回归测试集
```
