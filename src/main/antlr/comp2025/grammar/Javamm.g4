grammar Javamm;

@header {
    package pt.up.fe.comp2025;
}


CLASS : 'class' ;
PUBLIC : 'public' ;
STATIC : 'static' ;
RETURN : 'return' ;
IF : 'if' ;
ELSE : 'else' ;
TRUE : 'true' ;
FALSE : 'false' ;
WHILE : 'while' ;
EXTENDS : 'extends' ;
THIS : 'this' ;
INTEGER : ([0-9] | [1-9][0-9]*);
ID : [a-zA-Z_$][a-zA-Z_$0-9]* ;

WS : [ \t\n\r\f]+ -> skip ;
COMMENT : '//' ~[\r\n]* '\n' -> skip ;
MULTILINE_COMMENT : '/*' .*? '*/' -> skip ;

program
    : importDecl* classDecl EOF
    ;

// Because the path is not checked to verify i is valid, only the last segment is needed
importDecl locals[String lastPart]
    : 'import' name+=ID ('.' name+=ID )* ';' {
        $lastPart = $name.get($name.size() - 1).getText();
    }
    ;

classDecl
    : CLASS name=ID (EXTENDS extendedClass=ID)? '{' varDecl* methodDecl* '}'
    ;

methodDecl locals[boolean isPublic=false, boolean isStatic = false]
    : (PUBLIC {$isPublic=true;})?  type name=ID '(' (param (',' param)* )?  ')' '{' varDecl* stmt* returnStmt '}' #Method
    | (PUBLIC {$isPublic=true;})? (STATIC{$isStatic=true;}) type name=ID '(' param ')' '{' varDecl* stmt* '}'                          #Main
    ;

varDecl
    : type name=ID ';'
    ;

type locals[boolean isArray=false, boolean isVararg=false]
    : name='int' '[' ']'{$isArray=true;}
    | name='int' '...'{$isVararg=true; $isArray=true;}
    | name='boolean'
    | name='int'
    | name='String'
    | name='String' '[' ']' {$isArray=true;}
    | name='void'
    | name=ID
    ;

returnStmt
    : RETURN expr ';'
    ;

param
    : type name=ID ;

stmt
    : '{' stmt* '}'                     #BlockStmt
    | IF '(' expr ')' stmt ELSE stmt    #IfStmt
    | WHILE '(' expr ')' stmt           #WhileExpr
    | expr ';'                          #Expression
    | name=ID '=' expr ';'              #AssignStmt
    | name=ID '[' expr ']' '=' expr ';' #AssignStmtArray
    ;

expr
    : '(' expr ')'                                      #Parenthesis
    | expr '[' expr ']'                                 #ArrayIndex
    | 'new' name=ID '(' ')'                             #DeclareObject
    | 'new' 'int' '[' expr ']'                          #DeclareArray
    | expr '.' name=ID '(' ( expr ( ',' expr )* )? ')'  #MethodCall
    | expr '.' name=ID                                  #Length
    | '!' expr                                          #Negation
    | expr op= ('*' | '/') expr                         #BinaryExpr
    | expr op= ('+' | '-') expr                         #BinaryExpr
    | expr op= ('<' | '>' | '<=' | '>=') expr           #BinaryExprBool
    | expr op= '&&' expr                                #BooleanExpr
    | '[' ( expr ( ',' expr )* )? ']'                   #ArrayValues
    | value=INTEGER                                     #IntegerLiteral
    | value=TRUE                                        #BooleanLiteral
    | value=FALSE                                       #BooleanLiteral
    | value=ID                                          #VarRefExpr
    | value=THIS                                        #ThisExpr
    ;