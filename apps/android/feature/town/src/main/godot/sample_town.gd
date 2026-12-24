## An invented town for the preview build and for testing. No real people or messages.
extends RefCounted

static func town() -> Dictionary:
	var hour: int = Time.get_datetime_dict_from_system().hour
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--hour="):
			hour = int(arg.trim_prefix("--hour="))
	var part := "morning" if hour >= 5 and hour < 12 else ("afternoon" if hour >= 12 and hour < 17 else "evening")
	return {
		"hour": hour,
		"title": "Good %s" % part,
		"subtitle": "Zuri Town · sample",
		"garden": 11,
		"doors": ["thandiwe", "chanda", "mum"],
		"done": [],
		"people": [
			{"id": "thandiwe", "name": "Thandiwe", "state": "waiting", "floors": 2, "bond": "Close friend", "note": "waiting since 06:40",
				"last": "Are we still on for Saturday? I need to tell the others.", "why": "They asked a question. A quick yes would do.",
				"line": "Thandiwe asked about Saturday this morning. They're planning around you, so even a short yes helps."},
			{"id": "chanda", "name": "Chanda Mwila", "state": "promise", "floors": 3, "bond": "Key customer", "note": "promised yesterday",
				"last": "No rush, but could you send the revised quote this week?", "why": "You promised them a revised quote.",
				"line": "You told Chanda a revised quote was coming. Keeping that promise is today's quiet win."},
			{"id": "mum", "name": "Mum", "state": "waiting", "floors": 3, "bond": "Family", "note": "waiting since yesterday",
				"last": "The clinic moved my knee appointment to the 14th. Can you take me?", "why": "Their appointment is on the 14th.",
				"line": "Mum wants to know about the 14th. It would be a lovely one to close before lunch."},
			{"id": "bwalya", "name": "Bwalya", "state": "quiet", "floors": 2, "bond": "Old friend", "note": "quiet for 19 days",
				"last": "Haha yes, let's do it soon!", "why": "You usually talk every week.",
				"line": "Bwalya's gone quiet. No hurry, but a hello would wake that garden up."},
			{"id": "natasha", "name": "Natasha", "state": "fine", "floors": 2, "bond": "Colleague", "note": "spoke yesterday",
				"last": "Cake on Saturday, don't forget!", "why": ""},
			{"id": "kalulu", "name": "Kalulu Irrigation", "state": "quiet", "floors": 1, "bond": "Supplier", "note": "quiet for 40 days",
				"last": "We'll confirm stock next month.", "why": "They were going to confirm stock."},
			{"id": "mutale", "name": "Mutale", "state": "fine", "floors": 1, "bond": "Neighbour", "note": "spoke on Sunday",
				"last": "Thanks for the ladder!", "why": ""},
		],
	}

static func business() -> Dictionary:
	return {
		"connected": true,
		"customers": {"count": 24, "atRisk": 2, "owed": "K8.4k"},
		"leads": {"count": 11, "needsReply": 3},
		"deals": {"open": 5, "value": "K42k"},
		"projects": {"active": 3, "overdue": 1},
		"catalog": {"count": 38, "low": 4, "out": 1},
		"suppliers": {"count": 6},
		"documents": {"unpaid": 4, "drafts": 2},
		"money": {"collected": "K96k", "owed": "K18k", "collectedCents": 9600000, "owedCents": 1800000},
		"suggestions": 2,
		"goals": {"active": 3, "achieved": 2, "progress": [80, 45, 10]},
		"calendar": {"week": 5},
		"timeline": {"recent": 7},
		"notes": {"count": 6, "pinned": 2},
		"tree": {"count": 19, "owed": 3},
		"people": {"count": 32, "quiet": 4},
		"nudgehouse": {"count": 3},
		"notices": {"unread": 2},
	}

static func drafts(id: String) -> Dictionary:
	var options := {
		"thandiwe": [["Yes", "Yes, Saturday is on! Count me in."], ["Warm", "Wouldn't miss it. Want me to bring anything?"], ["Ask", "I think so! What time are you all meeting?"]],
		"chanda": [["Today", "Morning Chanda, the revised quote is coming to you today."], ["Date", "I'll have the revised quote with you by Friday."], ["Check", "Before I revise it, has the quantity changed?"]],
		"mum": [["Yes", "Of course, Mum. I'll take you on the 14th."], ["Time", "Yes. What time do they want you there?"], ["Care", "I'll take you. How is the knee today?"]],
		"bwalya": [["Hello", "Hey! You crossed my mind. How have you been?"], ["Plan", "We said soon, so how about this weekend?"], ["Light", "It's been too quiet over here. Tell me everything."]],
	}
	var list: Array = options.get(id, [["Hello", "Hi! Just thinking of you. How are things?"], ["Warm", "Hope your week is going well."]])
	return {"options": list.map(func(o): return {"label": o[0], "text": o[1]}), "sendable": id != "kalulu", "note": "Sample drafts. Nothing is sent from the preview." if id != "kalulu" else "Zuri can't send to this chat from here."}
