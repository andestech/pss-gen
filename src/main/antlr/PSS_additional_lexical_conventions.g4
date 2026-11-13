//
// B.21 Additional lexical conventions
// 

grammar PSS_additional_lexical_conventions;

LINE_COMMENT : '//' .*? '\r'? '\n' -> skip ;

COMMENT : '/*' .*? '*/' -> skip ;

ID : [a-zA-Z_] [a-zA-Z0-9_]* ;

RANGE : '..' ;

// No rule uses this one: it makes the lexer reserve the keywords that PSS 2.1, 3.0 and 3.1 added (PSS 3.1 Section 4.4, Table 3).
// VerboseListener reads the list from it to name such a keyword in a syntax error.
reserved_keyword
	: 'annotation'
	| 'atomic'
	| 'concat'
	| 'cover'
	| 'dist'
	| 'eventually'
	| 'float32'
	| 'float64'
	| 'monitor'
	| 'mutable'
	| 'numeric'
	| 'overlap'
	| 'pre_body'
	| 'randomize'
	| 'soft'
	| 'this'
	| 'yield'
;

string_literal
	: QUOTED_STRING
	| TRIPLE_QUOTED_STRING
;

QUOTED_STRING : '"' ( ~ [\\\n\r"] | '\\' ~ [\n\r] )* '"' ;


filename_string : string_literal ;

ESC : '\\"' | '\\\\' ;
TRIPLE_QUOTED_STRING : '"""' .*? '"""' ;

WS : [ \t\n\r]+ -> channel (HIDDEN) ;
