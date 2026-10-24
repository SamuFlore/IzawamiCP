# IZAWAMI COMPILER

## 目录

```text IzawamiCP
|- docs
|- src
    |- frontend
        |- ast
            |- exp       
            |- token
                |- TokenNode.java    终结符基类
            |- decl
            |- func
            |- stmt
            |- block
            |- CompUnit.java 语法分析起点
            |- Node.java     全体节点基类
            |- NonTerminalNode.java      非终结符基类
            |- SyntaxType.java       语法类型枚举
        |- error    错误处理
        |- lexer    词法分析
        |- parser   语法分析
        |- FrontEnd.java
    |- midend
    |- backend
    |- io
        |- FileIO.java   读写文件
    |- Compiler.java     编译器入口
    |- config.json       配置文件
|- test
    |- frontend
        |- parser
            |- ParserTest.java
```
