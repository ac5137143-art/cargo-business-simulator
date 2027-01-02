extends CanvasLayer
## Сенсорное управление: руль-зона слева, педали справа, кнопка вида.
## События ловим в _input() и проверяем попадание в прямоугольник — это надёжнее
## gui_input на Android (там мышь эмулируется из касаний и легко получить двойную обработку).

signal steer_changed(value: float)
signal throttle_changed(value: float)
signal brake_changed(value: float)
signal view_toggled()

var steer := 0.0
var throttle := 0.0
var brake := 0.0

var _steer_zone: Panel
var _steer_knob: ColorRect
var _gas_btn: Panel
var _brake_btn: Panel
var _view_btn: Panel

var _steer_touch := -1
var _gas_touch := -1
var _brake_touch := -1

const COL_STEER := Color(0.11, 0.23, 0.35, 0.72)
const COL_PEDAL := Color(0.14, 0.20, 0.21, 0.72)
const COL_BTN := Color(0.17, 0.19, 0.22, 0.72)
const COL_ACTIVE := Color(0.30, 0.55, 0.82, 0.95)

func _ready() -> void:
	layer = 10
	_build()

func _build() -> void:
	_steer_zone = _make_panel(COL_STEER)
	_steer_zone.anchor_left = 0.02
	_steer_zone.anchor_right = 0.44
	_steer_zone.anchor_top = 0.70
	_steer_zone.anchor_bottom = 0.98
	add_child(_steer_zone)

	_steer_knob = ColorRect.new()
	_steer_knob.color = Color(0.95, 0.96, 0.98, 0.95)
	_steer_knob.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_steer_zone.add_child(_steer_knob)

	var st := Label.new()
	st.text = "РУЛЬ"
	st.add_theme_font_size_override("font_size", 14)
	st.add_theme_color_override("font_color", Color(1, 1, 1, 0.55))
	st.mouse_filter = Control.MOUSE_FILTER_IGNORE
	st.set_anchors_and_offsets_preset(Control.PRESET_CENTER_TOP)
	_steer_zone.add_child(st)

	_brake_btn = _make_button("ТОРМОЗ", COL_PEDAL, 18)
	_brake_btn.anchor_left = 0.66
	_brake_btn.anchor_right = 0.79
	_brake_btn.anchor_top = 0.72
	_brake_btn.anchor_bottom = 0.98
	add_child(_brake_btn)

	_gas_btn = _make_button("ГАЗ", COL_PEDAL, 22)
	_gas_btn.anchor_left = 0.80
	_gas_btn.anchor_right = 0.98
	_gas_btn.anchor_top = 0.68
	_gas_btn.anchor_bottom = 0.98
	add_child(_gas_btn)

	_view_btn = _make_button("ВИД", COL_BTN, 16)
	_view_btn.anchor_left = 0.86
	_view_btn.anchor_right = 0.98
	_view_btn.anchor_top = 0.05
	_view_btn.anchor_bottom = 0.15
	add_child(_view_btn)

func _make_panel(c: Color) -> Panel:
	var p := Panel.new()
	var sb := StyleBoxFlat.new()
	sb.bg_color = c
	sb.set_corner_radius_all(18)
	sb.set_border_width_all(2)
	sb.border_color = Color(1, 1, 1, 0.25)
	p.add_theme_stylebox_override("panel", sb)
	p.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return p

func _make_button(text: String, c: Color, fsize: int) -> Panel:
	var p := _make_panel(c)
	var l := Label.new()
	l.text = text
	l.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	l.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	l.add_theme_font_size_override("font_size", fsize)
	l.add_theme_color_override("font_color", Color(1, 1, 1))
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	l.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)
	p.add_child(l)
	return p

func _process(_delta: float) -> void:
	if _steer_zone and _steer_knob:
		var w := _steer_zone.size.x
		var h := _steer_zone.size.y
		var r := h * 0.28
		_steer_knob.size = Vector2(r * 2.0, r * 2.0)
		_steer_knob.position = Vector2(w * 0.5 + steer * (w * 0.5 - r) - r, h * 0.5 - r)

func _input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		var e := event as InputEventScreenTouch
		if e.pressed:
			_on_press(e.index, e.position)
		else:
			_on_release(e.index)
	elif event is InputEventScreenDrag:
		var d := event as InputEventScreenDrag
		if d.index == _steer_touch:
			_set_steer(d.position.x)
	elif event is InputEventMouseButton:
		# отладка на десктопе
		var m := event as InputEventMouseButton
		if m.button_index == MOUSE_BUTTON_LEFT:
			if m.pressed:
				_on_press(-2, m.position)
			else:
				_on_release(-2)

func _on_press(index: int, pos: Vector2) -> void:
	if _view_btn.get_global_rect().has_point(pos):
		view_toggled.emit()
		_view_btn.self_modulate = COL_ACTIVE
		get_viewport().set_input_as_handled()
		return
	_view_btn.self_modulate = Color(1, 1, 1)
	if _gas_btn.get_global_rect().has_point(pos):
		_gas_touch = index
		throttle = 1.0
		_gas_btn.self_modulate = COL_ACTIVE
		throttle_changed.emit(throttle)
		get_viewport().set_input_as_handled()
		return
	if _brake_btn.get_global_rect().has_point(pos):
		_brake_touch = index
		brake = 1.0
		_brake_btn.self_modulate = COL_ACTIVE
		brake_changed.emit(brake)
		get_viewport().set_input_as_handled()
		return
	if _steer_zone.get_global_rect().has_point(pos):
		_steer_touch = index
		_set_steer(pos.x)
		get_viewport().set_input_as_handled()

func _on_release(index: int) -> void:
	if index == _gas_touch:
		_gas_touch = -1
		throttle = 0.0
		_gas_btn.self_modulate = Color(1, 1, 1)
		throttle_changed.emit(throttle)
	if index == _brake_touch:
		_brake_touch = -1
		brake = 0.0
		_brake_btn.self_modulate = Color(1, 1, 1)
		brake_changed.emit(brake)
	if index == _steer_touch:
		_steer_touch = -1
		steer = 0.0
		steer_changed.emit(steer)

func _set_steer(x: float) -> void:
	var r := _steer_zone.get_global_rect()
	if r.size.x <= 0.0:
		return
	var t := clampf(((x - r.position.x) / r.size.x - 0.5) * 2.0, -1.0, 1.0)
	# нелинейная характеристика: точнее в центре
	steer = t * (0.45 + 0.55 * absf(t))
	steer_changed.emit(steer)
