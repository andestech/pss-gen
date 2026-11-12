//
// B.20 Additional lexical conventions
// 

grammar PSS_additional_lexical_conventions;

LINE_COMMENT : '//' .*? '\r'? '\n' -> skip ;

COMMENT : '/*' .*? '*/' -> skip ;

ID : [a-zA-Z_] [a-zA-Z0-9_]* ;

RANGE : '..' ;

// No rule uses this one: it makes the lexer reserve the keywords that PSS 2.1 and 3.0 added (PSS 3.0 Section 4.4, Table 3).
// VerboseListener reads the list from it to name such a keyword in a syntax error.
reserved_keyword_3_0
	: 'atomic'
	| 'concat'
	| 'cover'
	| 'dist'
	| 'eventually'
	| 'float32'
	| 'float64'
	| 'monitor'
	| 'pre_body'
	| 'randomize'
	| 'this'
	| 'yield'
;

string_literal
	: QUOTED_STRING
	| TRIPLE_QUOTED_STRING
;

QUOTED_STRING : '"' ( ~ [\\\n\r"] | '\\' ~ [\n\r] )* '"' ;


filename_string : QUOTED_STRING ;

ESC : '\\"' | '\\\\' ;
TRIPLE_QUOTED_STRING : '"""' .*? '"""' ;

WS : [ \t\n\r]+ -> channel (HIDDEN) ;
