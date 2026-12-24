## The only way data gets in or out. Inside the app this talks to the "ZuriTown" Android plugin;
## with no plugin (the preview build and desktop) it plays an invented town.
extends Node

const Sample := preload("res://sample_town.gd")

signal snapshot(data: Dictionary)
signal drafts(person_id: String, result: Dictionary)
signal send_result(person_id: String, ok: bool, message: String)
signal business(data: Dictionary)

var _android: Object
var _sample: Dictionary

func start() -> void:
	if Engine.has_singleton("ZuriTown"):
		_android = Engine.get_singleton("ZuriTown")
		_android.connect("snapshot_changed", func(json): _on_snapshot(json))
		_android.connect("drafts_ready", func(id, json): drafts.emit(id, _parse(json)))
		_android.connect("send_done", func(id, ok, message): send_result.emit(id, ok, message))
		_android.connect("business_ready", func(json): business.emit(_parse(json)))
		_android.townReady()
	else:
		_sample = Sample.town()
		snapshot.emit.call_deferred(_sample)

## "studio" when the town was opened from Business Studio.
func start_at() -> String:
	if _android:
		return String(_android.startAt())
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--start="):
			return arg.trim_prefix("--start=")
	return ""

## The figures for Business Bay's buildings.
func request_business() -> void:
	if _android:
		_android.requestBusiness()
		return
	await get_tree().create_timer(0.2).timeout
	business.emit(Sample.business())

func is_sample() -> bool:
	return _android == null

func _on_snapshot(json: String) -> void:
	var data := _parse(json)
	if not data.is_empty():
		snapshot.emit(data)

func _parse(json: String) -> Dictionary:
	var parsed: Variant = JSON.parse_string(json)
	return parsed if parsed is Dictionary else {}

func request_drafts(id: String) -> void:
	if _android:
		_android.requestDrafts(id)
		return
	await get_tree().create_timer(0.55).timeout
	drafts.emit(id, Sample.drafts(id))

func send(id: String, text: String) -> void:
	if _android:
		_android.send(id, text)
		return
	await get_tree().create_timer(0.45).timeout
	send_result.emit(id, true, "")

## Opens the conversation in the app. With [text], copies it first so it can be pasted.
func open_chat(id: String, text := "") -> void:
	if _android:
		_android.openChat(id, text)

## Leaves the town for another part of the app: "chats", "studio", "memory" or "nudges".
func open_place(kind: String) -> void:
	if _android:
		_android.openPlace(kind)

func later(id: String) -> void:
	if _android:
		_android.later(id)

func close() -> void:
	if _android:
		_android.closeTown()
	else:
		get_tree().quit()

func haptic(kind: String) -> void:
	if _android:
		_android.haptic(kind)
