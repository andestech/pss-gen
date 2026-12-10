//
// B.5 Functions
//


grammar PSS_functions;


procedural_function
	: platform_qualifier? pure='pure'? is_static='static'? 'function'
          function_prototype '{' procedural_stmt* '}'
;

function_decl
	: platform_qualifier? pure='pure'? is_static='static'? 'function' function_prototype ';'
;

function_prototype
	: function_return_type function_identifier function_parameter_list_prototype
;

function_return_type
	: 'void'
	| data_type
;

function_parameter_list_prototype
	: '(' (function_parameter (',' function_parameter)* )? ')'
	| '(' (function_parameter ',')* varargs_parameter ')'
;

// PSS 3.1 has no struct in ref_type_category; the 'ref' 'struct' alternatives parse
// that form only to report it with the rule of PSS 3.1 Section 20.2.5. Likewise
// 'const' with a direction parses only to report it with PSS 3.1 Section 20.2.3 a).
function_parameter
	: (function_parameter_dir is_const='const'? | is_const='const' function_parameter_dir?)? data_type identifier ('=' constant_expression)?
	| is_const='const'? type='type' identifier
	| is_const='const'? ref='ref' ref_type_category identifier
	| is_const='const'? plain_type_category identifier
	| ref='ref' 'struct' identifier
;

function_parameter_dir
	: 'input'
	| 'output'
	| 'inout'
;

varargs_parameter
	: data_type '...' identifier
	| type='type' '...' identifier
	| ref='ref' ref_type_category '...' identifier
	| plain_type_category '...' identifier
	| ref='ref' 'struct' '...' identifier
;

