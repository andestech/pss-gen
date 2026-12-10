//
// B.20 Numbers and literals
//

grammar PSS_numbers_and_literals;


number
	: BIN_NUMBER
	| OCT_NUMBER
	| DEC_NUMBER
	| HEX_NUMBER
	| based_bin_number
	| based_oct_number
	| based_dec_number
	| based_hex_number
	| floating_point_number
;

floating_point_number
	: FLOAT_NUMBER
;

BIN_NUMBER: '0' [bB] [01] [01_]* ;

// PSS 3.1 Section 4.6.2: a digit on each side of the point, so that 1..5 stays a range.
FLOAT_NUMBER
	: [0-9] [0-9_]* '.' [0-9] [0-9_]* ( [eE] [+-]? [0-9] [0-9_]* )?
	| [0-9] [0-9_]* [eE] [+-]? [0-9] [0-9_]*
;

OCT_NUMBER: '0' [0-7_]* ;

DEC_NUMBER:  [1-9] [0-9_]*;

HEX_NUMBER: '0' [xX] [0-9a-fA-F] [0-9a-fA-F_]* ;

// PSS 3.1 Section 4.6.1: the apostrophe, the optional s and the base format are contiguous, and
// the digits follow the base format, optionally after white space (the WS characters).
BASED_BIN_LITERAL : '\'' [sS]? [bB] [ \t\n\r]* [01] [01_]* ;

BASED_OCT_LITERAL : '\'' [sS]? [oO] [ \t\n\r]* [0-7] [0-7_]* ;

BASED_DEC_LITERAL : '\'' [sS]? [dD] [ \t\n\r]* [0-9] [0-9_]* ;

BASED_HEX_LITERAL : '\'' [sS]? [hH] [ \t\n\r]* [0-9a-fA-F] [0-9a-fA-F_]* ;

// An apostrophe that starts no based literal, as in 8'|hF or 8' hF: a token no parser rule
// takes, so the parser reports it at its location instead of the lexer dropping it.
APOSTROPHE : '\'' ;

based_bin_number : DEC_NUMBER? BASED_BIN_LITERAL ;

based_oct_number : DEC_NUMBER? BASED_OCT_LITERAL ;

based_dec_number : DEC_NUMBER? BASED_DEC_LITERAL ;

based_hex_number : DEC_NUMBER? BASED_HEX_LITERAL ;

aggregate_literal
	: empty_aggregate_literal
	| value_list_literal
	| map_literal
	| struct_literal
;

empty_aggregate_literal
	: '{' '}'
;

value_list_literal
	: '{' expression (',' expression)* '}'
;

map_literal
	: '{' map_literal_item (',' map_literal_item)* '}'
;

map_literal_item
	: expression ':' expression
;

struct_literal
	: '{' struct_literal_item (',' struct_literal_item)* '}'
;

struct_literal_item
	: '.' identifier '=' expression
;

bool_literal
	: 'true'
	| 'false'
;

null_ref
	: 'null'
;


