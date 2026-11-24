//
// B.4 Exec blocks
//


grammar PSS_exec;

exec_block_stmt
	: exec_block
	| target_code_exec_block
	| target_file_exec_block
;

exec_block
	: 'exec' exec_kind '{' procedural_stmt* '}'
;

// init is no keyword (PSS 3.1 Table 3 does not list it), so it is a legal name; it is
// matched here by its text only so that exec init gets an error that names exec init_up.
exec_kind
	: 'pre_solve'
	| 'post_solve'
	| 'pre_body'
	| 'body'
	| 'header'
	| 'declaration'
	| 'run_start'
	| 'run_end'
	| 'init_down'
	| 'init_up'
	| {_input.LT(1).getText().equals("init")}? ID
;

exec_super_stmt
	: 'super' ';'
;

target_code_exec_block
	: 'exec' exec_kind language_identifier '=' (exec_block_tag ':')? string_literal ';'
;

target_file_exec_block
	: 'exec' 'file' filename_string '=' (exec_block_tag ':')? string_literal ';'
;

exec_block_tag
	: type_identifier struct_literal?
;





