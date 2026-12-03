package com.example.pipeline

import java.text.Normalizer

data class SyllableFixResult(
    val cleanedText: String,
    val fixCount: Int,
    val slidingSpaceFixes: Int = 0,
    val mergeFixes: Int = 0,
    val reasons: List<String> = emptyList()
)

/**
 * 100% Offline Sentence-Context Vietnamese Spacing & Syllable Re-Segmentation Engine.
 *
 * Uses Whole-Clause Beam Viterbi Dynamic Programming over 4-Tier Unigram + Compound-Aware Bigram
 * + Trigram Frequency Scoring (`OfflineVietnameseDict`):
 *
 * - Scans each full punctuation-delimited clause as a single semantic unit rather than greedy
 *   isolated 2-word patches, allowing chained broken words (e.g., `"th ường xu yên"` -> `"thường xuyên"`,
 *   `"ho àn to àn tự nhi ên"` -> `"hoàn toàn tự nhiên"`, `"ch uyển đ ộng"` -> `"chuyển động"`) and
 *   accidental valid-fragment splits (e.g., `"thường xu yên lặng lẽ"` -> `"thường xuyên lặng lẽ"`)
 *   to reinforce each other across full sentence context.
 * - Tier 1 (Common real syllables): +1000
 * - Tier 2 (Disjoint compound Bigram): +2500 (overlapping non-trigram continuation: +1000)
 * - Trigram phrase coherence bonus: +2000
 * - Semantic Unlinked-Merge Normalization (+1000): compensates the 2->1 unigram count drop ONLY
 *   when merging two unlinked Tier-1 fragments into a Tier-1 word that bonds into a real compound
 *   with its left or right sentence neighbor.
 * - Tier 3 (Rare but real valid syllables): +50
 * - Tier 4 (Ghost / theoretical / OCR artifact syllables): -5000
 *
 * Replacement Rule:
 * - Every edited span must improve local + sentence-context score by `>= MIN_SCORE_GAIN (1500)`,
 *   strictly protecting valid Vietnamese prose, proper nouns, and punctuation boundaries.
 * - Clean-clause O(M) fast-path keeps full chapter (~2,300 words) runtime well under 50ms.
 */
class VietnameseSyllableFixer(
    private val dict: OfflineVietnameseDict = OfflineVietnameseDict
) {

    companion object {
        const val MIN_SCORE_GAIN: Int = 1500
        private const val OVERLAP_BIGRAM_BONUS: Int = 1000
        private const val MERGE_COHERENCE_BONUS: Int = 1000
        private const val BEAM_WIDTH: Int = 12
        private const val MAX_CHAR_CANDIDATES: Int = 4
        private const val MAX_SYLLABLE_LEN: Int = 8
        private const val MAX_WINDOW_CHARS: Int = 24
        private const val MAX_OUTPUT_SEGMENTS: Int = 3
        private const val NEG_INF: Int = Int.MIN_VALUE / 4

        /**
         * Right-context words that form legitimate Vietnamese compounds starting with standalone "y"
         * (e.g., "y học", "y tế", "y sĩ", "y tá", "y như", "y hệt").
         */
        private val Y_COMPOUND_RIGHT_WORDS: Set<String> = hashSetOf(
            "học", "tế", "sĩ", "tá", "khoa", "viện", "dược", "đức", "án", "bạ",
            "cụ", "lệnh", "sinh", "sư", "thuật", "vụ", "phục", "trang",
            "như", "hệt", "nguyên", "chang", "xì", "đúc", "rằng"
        )

        /**
         * Curated fallback set of common English words using Vietnamese-compatible letters (no f/j/w/z)
         * so English terms are protected even when `en_words.txt` has not been loaded yet (e.g., unit tests).
         */
        private val COMMON_ENGLISH_FALLBACK_WORDS: Set<String> = hashSetOf(
            "about", "access", "account", "action", "active", "actual", "added", "address", "admin",
            "adult", "agent", "agree", "ahead", "album", "alert", "align", "alive", "allow", "almost",
            "alone", "along", "alpha", "already", "also", "always", "among", "amount", "anchor",
            "android", "angel", "anger", "angle", "animal", "answer", "anyone", "apple", "apply",
            "area", "arena", "argue", "arise", "army", "around", "array", "arrive", "artist", "aside",
            "asset", "assist", "assume", "attach", "attack", "attend", "audio", "audit", "author",
            "auto", "avatar", "avoid", "award", "aware", "back", "backup", "badge", "balance", "band",
            "bank", "base", "basic", "basis", "batch", "beach", "bear", "beat", "beauty", "became",
            "because", "become", "begin", "behind", "being", "belief", "below", "bench", "best",
            "beta", "better", "beyond", "bill", "binary", "bind", "bird", "birth", "black", "blade",
            "blame", "blank", "blast", "blend", "bless", "blind", "block", "blog", "blood", "bloom",
            "blue", "board", "boat", "body", "bold", "bond", "bone", "bonus", "book", "books", "boost",
            "boot", "border", "born", "boss", "both", "bottom", "bound", "box", "brain", "branch",
            "brand", "brave", "bread", "break", "breath", "bridge", "bright", "bring", "broad", "broke",
            "brother", "brown", "brush", "budget", "build", "built", "bulk", "bullet", "bundle", "burn",
            "burst", "business", "busy", "button", "buyer", "byte", "cabin", "cable", "cache", "cake",
            "call", "calm", "camera", "camp", "campus", "cancel", "cancer", "candle", "canvas", "card",
            "care", "career", "carry", "cart", "case", "cash", "cast", "catch", "cause", "cell",
            "center", "centre", "chain", "chair", "chance", "change", "channel", "chapter", "charge",
            "chart", "chase", "chat", "cheap", "check", "cheek", "cheer", "cheese", "chest", "child",
            "chill", "china", "chip", "choice", "choose", "chrome", "chunk", "church", "circle", "cite",
            "city", "claim", "clamp", "clan", "class", "clean", "clear", "click", "client", "climb",
            "clip", "clock", "clone", "close", "cloth", "cloud", "club", "clue", "cluster", "coach",
            "coast", "coat", "code", "coding", "coin", "cold", "collar", "color", "colour", "column",
            "combat", "come", "comedy", "comic", "coming", "commit", "common", "compact", "company",
            "compare", "compose", "computer", "concept", "connect", "console", "contact", "content",
            "context", "control", "convert", "cook", "cool", "copy", "core", "corner", "correct",
            "cost", "cotton", "couch", "could", "count", "counter", "country", "couple", "course",
            "court", "cousin", "cover", "crack", "craft", "crash", "crazy", "cream", "create", "credit",
            "creek", "crew", "crime", "crisp", "critic", "crop", "cross", "crowd", "crown", "crude",
            "cruel", "crush", "crypto", "crystal", "cube", "culture", "cup", "cure", "curious", "curl",
            "current", "cursor", "curve", "custom", "cycle", "daily", "damage", "dance", "danger",
            "dare", "dark", "dash", "data", "database", "date", "daughter", "dead", "deal", "dealer",
            "dean", "dear", "death", "debate", "debt", "debug", "decade", "decide", "deck", "decode",
            "deep", "deer", "defeat", "defend", "define", "degree", "delay", "delete", "deliver",
            "delta", "demand", "demo", "dense", "deny", "depart", "depend", "deploy", "depth", "derive",
            "desert", "design", "desire", "desk", "detail", "detect", "device", "devil", "devote",
            "dialog", "diary", "dice", "dict", "diet", "digital", "dinner", "direct", "dirt", "dirty",
            "disc", "disk", "display", "divide", "docker", "doctor", "document", "does", "dog",
            "dollar", "domain", "done", "donor", "door", "dose", "double", "doubt", "dough", "dozen",
            "draft", "drag", "dragon", "drain", "drama", "drank", "dream", "dress", "dried", "drill",
            "drink", "drive", "driver", "drop", "dropbox", "drove", "drug", "drum", "drunk", "dual",
            "duck", "duke", "dull", "dumb", "dump", "during", "dust", "duty", "dynamic", "each",
            "eager", "eagle", "early", "earn", "earth", "ease", "east", "easy", "echo", "edge", "edit",
            "editor", "effect", "effort", "eight", "either", "elbow", "elder", "elect", "element",
            "elite", "else", "email", "embed", "emerge", "emotion", "empire", "employ", "empty",
            "enable", "encode", "ended", "ending", "enemy", "energy", "engage", "engine", "english",
            "enhance", "enjoy", "enough", "ensure", "enter", "entire", "entity", "entry", "equal",
            "equip", "erase", "error", "escape", "essay", "estate", "ethics", "ethnic", "europe",
            "even", "evening", "event", "ever", "every", "exact", "exam", "example", "exceed", "excel",
            "except", "excess", "excuse", "exec", "execute", "exist", "exit", "expand", "expect",
            "expert", "expire", "export", "expose", "extend", "extra", "fabric", "face", "fact",
            "factor", "fade", "fail", "fair", "faith", "fake", "fall", "false", "fame", "family",
            "famous", "fancy", "farm", "fast", "fatal", "fate", "father", "fault", "favor", "fear",
            "feast", "feature", "federal", "feed", "feel", "feet", "fell", "fellow", "female", "fence",
            "ferry", "fetch", "fever", "fiber", "field", "fierce", "fifth", "fifty", "fight", "figure",
            "file", "fill", "film", "filter", "final", "finance", "find", "fine", "finger", "finish",
            "fire", "firm", "first", "fish", "fist", "five", "fixed", "flag", "flame", "flash", "flat",
            "flavor", "fleet", "flesh", "flex", "flight", "flip", "float", "flock", "flood", "floor",
            "flour", "flow", "flower", "fluid", "flush", "flute", "flutter", "focus", "fold", "folder",
            "folk", "follow", "fond", "food", "fool", "foot", "force", "ford", "forest", "forge",
            "forget", "fork", "form", "formal", "format", "former", "fort", "forth", "forum", "fossil",
            "foster", "found", "four", "fourth", "frame", "france", "frank", "fraud", "free", "freeze",
            "french", "fresh", "friday", "friend", "fright", "frog", "from", "front", "frost", "frozen",
            "fruit", "fuel", "full", "fully", "fund", "funny", "fury", "fuse", "fusion", "future",
            "gain", "galaxy", "gallery", "game", "games", "gamma", "gang", "garage", "garden", "garlic",
            "gate", "gather", "gauge", "gave", "gaze", "gear", "gender", "gene", "general", "genius",
            "genre", "gentle", "german", "gesture", "ghost", "giant", "gift", "girl", "give", "given",
            "glad", "glance", "glare", "glass", "gleam", "glide", "global", "globe", "gloom", "glory",
            "gloss", "glove", "glow", "glue", "goal", "goat", "gold", "golden", "golf", "gone", "good",
            "google", "goose", "gospel", "gossip", "govern", "grab", "grace", "grade", "grain", "gram",
            "grand", "grant", "grape", "graph", "grasp", "grass", "grave", "gray", "great", "greed",
            "greek", "green", "greet", "grey", "grid", "grief", "grill", "grim", "grin", "grind",
            "grip", "groan", "groom", "gross", "group", "grove", "grow", "growth", "guard", "guess",
            "guest", "guide", "guild", "guilt", "guitar", "gulf", "habit", "hack", "hail", "hair",
            "half", "hall", "halo", "halt", "hammer", "hand", "handle", "hang", "happen", "happy",
            "harbor", "hard", "hardly", "harm", "harsh", "hash", "haste", "hate", "haul", "have",
            "haven", "hawk", "hazard", "head", "header", "heal", "health", "heap", "hear", "heard",
            "heart", "heat", "heaven", "heavy", "hedge", "heel", "height", "heir", "held", "hell",
            "hello", "helmet", "help", "hence", "herb", "herd", "here", "hero", "hidden", "hide",
            "high", "highly", "hike", "hill", "hint", "hire", "history", "hobby", "hold", "holder",
            "hole", "hollow", "holy", "home", "honest", "honey", "honor", "hood", "hook", "hope",
            "horizon", "horn", "horror", "horse", "host", "hotel", "hour", "house", "hover", "huge",
            "human", "humble", "humor", "hundred", "hung", "hunger", "hungry", "hunt", "hunter",
            "hurry", "hurt", "hybrid", "icon", "idea", "ideal", "ignore", "illegal", "illness",
            "image", "images", "imagine", "impact", "imply", "import", "impose", "income", "index",
            "india", "indian", "indie", "indoor", "infant", "inform", "inherit", "initial", "inject",
            "injure", "injury", "inland", "inlet", "inner", "input", "insect", "insert", "inside",
            "insist", "inspect", "install", "instant", "instead", "insult", "intact", "intake",
            "intend", "intent", "intern", "into", "intro", "invade", "invent", "invest", "invite",
            "invoke", "iron", "island", "isolate", "issue", "item", "items", "ivory", "jacket", "jail",
            "java", "jazz", "jean", "jeans", "jelly", "jersey", "jet", "jewel", "join", "joint",
            "joke", "jolly", "journal", "journey", "joy", "judge", "juice", "juicy", "july", "jump",
            "june", "jungle", "junior", "junk", "jury", "just", "justice", "keen", "keep", "keeper",
            "kept", "kernel", "kettle", "key", "keyboard", "kick", "kid", "kill", "killer", "kind",
            "king", "kingdom", "kiss", "kit", "kitchen", "kite", "knee", "knew", "knife", "knight",
            "knit", "knob", "knock", "knot", "know", "known", "kotlin", "label", "labor", "labour",
            "lace", "lack", "ladder", "lady", "laid", "lake", "lamb", "lamp", "land", "lane", "laptop",
            "large", "laser", "last", "late", "lately", "later", "latest", "latin", "latter", "laugh",
            "launch", "lava", "lawn", "layer", "layout", "lazy", "lead", "leader", "leaf", "league",
            "leak", "lean", "leap", "learn", "lease", "least", "leather", "leave", "lecture", "left",
            "legacy", "legal", "legend", "lemon", "lend", "length", "lens", "less", "lesson", "letter",
            "level", "lever", "liberal", "liberty", "library", "license", "lick", "life", "lift",
            "light", "like", "likely", "limb", "lime", "limit", "limp", "line", "linear", "linen",
            "liner", "link", "linux", "lion", "liquid", "list", "listen", "lite", "liter", "little",
            "live", "lively", "liver", "living", "load", "loader", "loaf", "loan", "lobby", "local",
            "locate", "lock", "locker", "lodge", "loft", "logic", "login", "logo", "lonely", "long",
            "look", "loop", "loose", "lord", "lore", "lose", "loser", "loss", "lost", "lotus", "loud",
            "lounge", "love", "lovely", "lover", "lower", "loyal", "luck", "lucky", "lump", "lunar",
            "lunch", "lung", "lure", "lush", "luxury", "lyric", "machine", "macos", "macro", "made",
            "magic", "magnet", "maid", "mail", "main", "major", "make", "maker", "male", "mall",
            "mama", "manage", "manager", "mango", "mania", "manner", "manual", "many", "maple",
            "marble", "march", "margin", "marine", "mark", "marker", "market", "marry", "marsh",
            "mask", "mass", "master", "match", "mate", "math", "matrix", "matter", "mature", "maybe",
            "mayor", "maze", "meadow", "meal", "mean", "meant", "measure", "meat", "medal", "media",
            "median", "medium", "meet", "melt", "member", "memo", "memory", "mental", "mentor", "menu",
            "mercy", "mere", "merely", "merge", "merit", "merry", "mesh", "mess", "message", "metal",
            "meter", "method", "metre", "metric", "metro", "micro", "middle", "midnight", "might",
            "mild", "mile", "milk", "mill", "million", "mime", "mind", "mine", "miner", "mini",
            "minimal", "minor", "mint", "minus", "minute", "mirror", "miss", "mission", "mist",
            "mix", "mixed", "mixer", "mobile", "mock", "mode", "model", "modem", "modern", "modest",
            "modify", "module", "moist", "mold", "mole", "moment", "monday", "money", "monitor",
            "monk", "monkey", "month", "mood", "moon", "moral", "more", "morning", "mortal", "moss",
            "most", "mostly", "mother", "motion", "motive", "motor", "mound", "mount", "mourn",
            "mouse", "mouth", "move", "movie", "much", "muck", "mud", "muffin", "mule", "multi",
            "murder", "muscle", "museum", "music", "musical", "must", "mute", "mutual", "myself",
            "myth", "nail", "naive", "naked", "name", "named", "namely", "narrow", "nasty", "nation",
            "native", "nature", "naval", "navy", "near", "nearby", "nearly", "neat", "neck", "need",
            "needle", "neglect", "neither", "neon", "nephew", "nerve", "nest", "network", "neural",
            "neutral", "never", "newer", "newly", "news", "next", "nice", "niche", "nick", "niece",
            "night", "nine", "ninety", "ninth", "noble", "node", "noise", "noisy", "nomad", "none",
            "noodle", "noon", "norm", "normal", "north", "nose", "notable", "notch", "note", "notes",
            "nothing", "notice", "notify", "notion", "noun", "novel", "novice", "nuclear", "nudge",
            "null", "number", "nurse", "nut", "nylon", "oasis", "oath", "obey", "object", "obtain",
            "obvious", "occur", "ocean", "octave", "odd", "odor", "offend", "offer", "office",
            "offline", "offset", "often", "oily", "okay", "older", "oldest", "olive", "omega", "omit",
            "once", "onion", "online", "only", "onset", "onto", "open", "opener", "opera", "operate",
            "opinion", "oppose", "optic", "option", "oracle", "oral", "orange", "orbit", "orchid",
            "order", "organ", "organic", "orient", "origin", "other", "otter", "ought", "ounce",
            "ours", "outer", "outfit", "outing", "outlet", "outline", "output", "outset", "outside",
            "oval", "oven", "over", "overall", "overcome", "overlap", "overlay", "overt", "owner",
            "oxide", "oxygen", "oyster", "ozone", "pace", "pack", "package", "packet", "pact", "paddle",
            "page", "pages", "paid", "pail", "pain", "paint", "pair", "palace", "pale", "palm", "pan",
            "panda", "panel", "panic", "pants", "papa", "paper", "parade", "parcel", "pardon", "parent",
            "paris", "park", "parlor", "parrot", "parse", "parser", "part", "partly", "partner",
            "party", "pass", "passage", "passed", "past", "pasta", "paste", "pastry", "patch", "patent",
            "path", "patient", "patio", "patrol", "patron", "pattern", "pause", "pave", "payment",
            "peace", "peach", "peak", "peanut", "pear", "pearl", "peasant", "pebble", "pedal", "peek",
            "peel", "peer", "pencil", "pending", "penguin", "penny", "people", "pepper", "percent",
            "perfect", "perform", "perfume", "perhaps", "peril", "period", "perish", "permit", "person",
            "petal", "petrol", "petty", "phase", "phone", "photo", "phrase", "piano", "pick", "picker",
            "pickle", "picnic", "picture", "piece", "pier", "pierce", "pigeon", "pile", "pill",
            "pillar", "pillow", "pilot", "pinch", "pine", "pink", "pint", "pioneer", "pipe", "pirate",
            "pistol", "piston", "pitch", "pity", "pixel", "pizza", "place", "plague", "plain", "plan",
            "plane", "planet", "plank", "plant", "plasma", "plastic", "plate", "plaza", "plea",
            "plead", "please", "pledge", "plenty", "pliers", "plot", "plough", "plow", "pluck", "plug",
            "plugin", "plum", "plumb", "plume", "plump", "plunge", "plural", "plus", "plush", "pocket",
            "podcast", "poem", "poet", "poetry", "point", "poise", "poison", "poke", "polar", "pole",
            "police", "policy", "polish", "polite", "poll", "pollen", "polo", "pond", "pony", "pool",
            "poor", "pope", "poplar", "poppy", "popular", "porch", "pore", "pork", "port", "portal",
            "porter", "portion", "pose", "posh", "post", "postal", "poster", "potato", "potent",
            "pottery", "pouch", "poultry", "pound", "pour", "powder", "power", "praise", "prank",
            "prawn", "pray", "prayer", "preach", "predict", "prefer", "prefix", "premier", "premise",
            "premium", "prepare", "present", "press", "pretty", "prevail", "prevent", "preview",
            "prey", "price", "prick", "pride", "priest", "primal", "primary", "prime", "prince",
            "print", "printer", "prior", "prism", "prison", "privacy", "private", "prize", "probe",
            "problem", "proceed", "process", "produce", "product", "profile", "profit", "program",
            "project", "prolong", "promise", "promote", "prompt", "prone", "prong", "proof", "prop",
            "propel", "proper", "prophet", "prose", "protect", "protein", "protest", "proud", "prove",
            "proven", "provide", "prowl", "proxy", "prune", "psalm", "public", "publish", "puck",
            "pudding", "puddle", "puff", "pull", "pulp", "pulse", "pump", "pumpkin", "punch", "pupil",
            "puppet", "puppy", "pure", "purely", "purge", "purple", "purpose", "purse", "pursue",
            "push", "puzzle", "pyramid", "python", "quack", "quad", "quail", "quake", "qualify",
            "quality", "quant", "quarry", "quart", "quarter", "quartz", "queen", "queer", "quell",
            "quench", "query", "quest", "queue", "quick", "quiet", "quill", "quilt", "quirk", "quit",
            "quite", "quiver", "quiz", "quota", "quote", "rabbit", "race", "racial", "rack", "radar",
            "radial", "radio", "radish", "radius", "raffle", "raft", "rage", "raid", "rail", "rain",
            "rainy", "raise", "raisin", "rake", "rally", "ramp", "ranch", "random", "range", "rank",
            "ransom", "rant", "rapid", "rare", "rarely", "rash", "rasp", "rate", "rather", "rating",
            "ratio", "ration", "rattle", "raven", "raw", "razor", "reach", "react", "read", "reader",
            "ready", "real", "reality", "realize", "really", "realm", "reap", "rear", "reason",
            "rebel", "reboot", "rebound", "rebuke", "recall", "recap", "recede", "receipt", "receive",
            "recent", "recess", "recipe", "recite", "reckon", "reclaim", "record", "recover", "recruit",
            "rector", "recur", "recycle", "redeem", "redial", "reduce", "reed", "reef", "reek", "reel",
            "refer", "refine", "reflect", "reform", "refresh", "refuge", "refund", "refusal", "refuse",
            "regain", "regard", "regent", "regime", "region", "regret", "regular", "reign", "rein",
            "reject", "rejoice", "relate", "relax", "relay", "release", "relent", "relic", "relief",
            "relieve", "relish", "reload", "rely", "remain", "remake", "remark", "remedy", "remind",
            "remix", "remnant", "remote", "removal", "remove", "rename", "render", "renew", "rent",
            "rental", "reopen", "repair", "repay", "repeal", "repeat", "repel", "repent", "replace",
            "replay", "reply", "report", "repose", "reprint", "reptile", "request", "require", "rescue",
            "resend", "resent", "reserve", "reset", "reside", "resign", "resin", "resist", "resolve",
            "resort", "respect", "respond", "rest", "restore", "result", "resume", "retail", "retain",
            "retake", "retire", "retort", "retrace", "retreat", "retro", "retry", "return", "reunion",
            "reunite", "reuse", "revamp", "reveal", "revel", "revenge", "revenue", "revere", "reverse",
            "revert", "review", "revile", "revise", "revival", "revive", "revoke", "revolt", "revolve",
            "reward", "rewind", "reword", "rework", "rewrite", "rhino", "rhyme", "rhythm", "ribbon",
            "rice", "rich", "richly", "rick", "riddle", "ride", "rider", "ridge", "rifle", "rift",
            "right", "rigid", "rigor", "rind", "ring", "rink", "rinse", "riot", "ripe", "ripen",
            "ripple", "rise", "risen", "riser", "risk", "risky", "rite", "ritual", "rival", "river",
            "rivet", "roach", "road", "roam", "roar", "roast", "robe", "robin", "robot", "robust",
            "rock", "rocket", "rocky", "rodeo", "rogue", "role", "roll", "roller", "roman", "romance",
            "romp", "roof", "rook", "rookie", "room", "roomy", "roost", "root", "rope", "rosary",
            "rose", "rosin", "roster", "rosy", "rotary", "rotate", "rotor", "rotten", "rouge", "rough",
            "round", "rouse", "route", "router", "routine", "rove", "rover", "rowdy", "royal", "rubber",
            "rubble", "ruby", "ruckus", "rudder", "rude", "rudely", "rueful", "ruffle", "rugby",
            "rugged", "ruin", "rule", "ruler", "rumble", "rummage", "rumor", "rump", "rumple", "run",
            "runner", "runny", "runt", "runway", "rural", "rush", "rust", "rustic", "rustle", "rusty",
            "ruth", "saber", "sable", "sabre", "sack", "sacred", "saddle", "sadly", "safari", "safe",
            "safely", "safety", "saffron", "saga", "sage", "said", "sail", "sailor", "saint", "sake",
            "salad", "salami", "salary", "sale", "saline", "saliva", "salmon", "salon", "saloon",
            "salsa", "salt", "salty", "salute", "salvage", "salve", "samba", "same", "sample", "sand",
            "sandal", "sandy", "sane", "sang", "sanity", "sank", "santa", "sapling", "sappy", "sardine",
            "sash", "sassy", "satan", "satchel", "satin", "satire", "satisfy", "saturn", "sauce",
            "saucer", "saucy", "sauna", "sausage", "savage", "save", "saver", "saving", "savior",
            "savor", "savory", "savvy", "sawdust", "sawmill", "saxophone", "saying", "scab", "scald",
            "scale", "scalp", "scam", "scamp", "scan", "scandal", "scanner", "scant", "scar", "scarab",
            "scarce", "scare", "scarf", "scarlet", "scary", "scatter", "scene", "scenery", "scenic",
            "scent", "scepter", "schema", "scheme", "scholar", "school", "science", "scoff", "scold",
            "scone", "scoop", "scoot", "scooter", "scope", "scorch", "score", "scorn", "scotch",
            "scour", "scout", "scowl", "scram", "scrap", "scrape", "scratch", "scrawl", "scream",
            "screech", "screen", "screw", "scribble", "scribe", "scrimp", "script", "scroll", "scrub",
            "scruff", "scrum", "sculpt", "scum", "scurry", "scurvy", "scuttle", "scythe", "seabird",
            "seafood", "seagull", "seal", "seam", "seaman", "seaport", "sear", "search", "season",
            "seat", "seaweed", "secede", "second", "secret", "sect", "section", "sector", "secular",
            "secure", "sedan", "sedate", "seduce", "seed", "seedy", "seek", "seeker", "seem", "seep",
            "seer", "seesaw", "segment", "seize", "seldom", "select", "self", "selfish", "sell",
            "seller", "seltzer", "semantic", "semicolon", "seminar", "senate", "senator", "send",
            "sender", "senile", "senior", "sense", "sensor", "sensory", "sent", "sentry", "sepia",
            "septet", "sequel", "sequin", "serene", "serf", "serge", "serial", "series", "serious",
            "sermon", "serpent", "serum", "servant", "serve", "server", "service", "servile", "sesame",
            "session", "setback", "settee", "setter", "setting", "settle", "settler", "setup", "seven",
            "seventh", "seventy", "sever", "several", "severe", "sew", "sewage", "sewer", "sewing",
            "shabby", "shack", "shackle", "shade", "shadow", "shady", "shaft", "shaggy", "shah",
            "shake", "shaker", "shaky", "shale", "shall", "shallow", "sham", "shaman", "shamble",
            "shame", "shampoo", "shank", "shanty", "shape", "shard", "share", "shark", "sharp",
            "shatter", "shave", "shawl", "sheaf", "shear", "sheath", "shed", "sheen", "sheep", "sheer",
            "sheet", "sheik", "shelf", "shell", "shelter", "shelve", "sheriff", "sherry", "shield",
            "shift", "shifty", "shimmer", "shin", "shine", "shingle", "shiny", "ship", "shire",
            "shirk", "shirt", "shiver", "shoal", "shock", "shoddy", "shoe", "shone", "shook", "shoot",
            "shop", "shopper", "shore", "shorn", "short", "shortly", "shot", "should", "shout",
            "shove", "shovel", "show", "shower", "shown", "showy", "shrank", "shred", "shrew",
            "shrewd", "shriek", "shrill", "shrimp", "shrine", "shrink", "shroud", "shrub", "shrug",
            "shrunk", "shuck", "shudder", "shuffle", "shun", "shunt", "shut", "shutter", "shuttle",
            "shyly", "sibling", "sick", "sicken", "sickle", "sickly", "side", "sidle", "siege",
            "siesta", "sieve", "sift", "sigh", "sight", "sigma", "sign", "signal", "signer", "signet",
            "silence", "silent", "silica", "silicon", "silk", "silken", "silky", "sill", "silly",
            "silo", "silt", "silver", "similar", "simmer", "simper", "simple", "simply", "since",
            "sincere", "sinew", "sing", "singe", "singer", "single", "singly", "sink", "sinner",
            "sinus", "siphon", "siren", "sirloin", "sirup", "sister", "sitcom", "site", "sitter",
            "situate", "sixth", "sixty", "size", "sizzle", "skate", "skater", "skein", "sketch",
            "skew", "skewer", "skid", "skier", "skiff", "skill", "skillet", "skim", "skimp", "skimpy",
            "skin", "skinny", "skip", "skipper", "skirt", "skit", "skulk", "skull", "skunk", "skyline",
            "slab", "slack", "slain", "slake", "slam", "slander", "slang", "slant", "slap", "slash",
            "slate", "slather", "slatted", "slave", "slaver", "slavery", "slay", "slayer", "sled",
            "sledge", "sleek", "sleep", "sleeper", "sleepy", "sleet", "sleeve", "sleigh", "slender",
            "slept", "sleuth", "slew", "slice", "slick", "slid", "slide", "slider", "slight", "slim",
            "slime", "slimy", "sling", "slink", "slinky", "slip", "slipper", "slit", "slither",
            "sliver", "slob", "slobber", "slog", "slogan", "sloop", "slop", "slope", "sloppy", "slosh",
            "slot", "sloth", "slouch", "slough", "slow", "slowly", "sludge", "slug", "slumber",
            "slump", "slung", "slunk", "slur", "slurp", "slush", "slushy", "slyly", "smack", "small",
            "smart", "smash", "smear", "smell", "smelly", "smelt", "smile", "smirk", "smite", "smith",
            "smitten", "smock", "smog", "smoke", "smoker", "smoky", "smooth", "smote", "smother",
            "smudge", "smug", "smuggle", "smut", "snack", "snafu", "snag", "snail", "snake", "snaky",
            "snap", "snapper", "snappy", "snare", "snarl", "snatch", "sneak", "sneaker", "sneaky",
            "sneer", "sneeze", "snicker", "snide", "sniff", "sniffle", "snip", "snipe", "sniper",
            "snippet", "snitch", "snob", "snoop", "snooze", "snore", "snorkel", "snort", "snout",
            "snow", "snowy", "snub", "snuck", "snuff", "snug", "snuggle", "soak", "soap", "soapy",
            "soar", "sober", "soccer", "social", "society", "sock", "socket", "soda", "sodden",
            "sodium", "sofa", "soft", "soften", "softly", "soggy", "soil", "sojourn", "solace",
            "solar", "sold", "solder", "soldier", "sole", "solely", "solemn", "solid", "solo",
            "soloist", "soluble", "solve", "solver", "solvent", "somber", "some", "somehow", "someone",
            "sonar", "sonata", "song", "sonic", "sonnet", "soon", "sooner", "soot", "soothe", "sooty",
            "soppy", "soprano", "sorbet", "sordid", "sore", "sorely", "sorrel", "sorrow", "sorry",
            "sort", "sortie", "sought", "soul", "soulful", "sound", "soundly", "soup", "soupy", "sour",
            "source", "souse", "south", "soviet", "sower", "space", "spacer", "spacy", "spade", "spam",
            "span", "spangle", "spaniel", "spanish", "spank", "spar", "spare", "spark", "sparkle",
            "sparrow", "sparse", "spasm", "spat", "spatial", "spatter", "spatula", "spawn", "speak",
            "speaker", "spear", "special", "species", "speck", "speckle", "speech", "speed", "speedy",
            "spell", "spend", "spent", "sperm", "sphere", "sphinx", "spice", "spicy", "spider",
            "spiffy", "spigot", "spike", "spiky", "spill", "spin", "spinach", "spinal", "spindle",
            "spine", "spinner", "spiny", "spiral", "spire", "spirit", "spit", "spite", "splash",
            "splat", "splay", "spleen", "splendid", "splice", "splint", "split", "spoil", "spoke",
            "spoken", "sponge", "spongy", "sponsor", "spoof", "spook", "spooky", "spool", "spoon",
            "spore", "sport", "sporty", "spot", "spotty", "spouse", "spout", "sprain", "sprang",
            "sprawl", "spray", "spread", "spree", "sprig", "spring", "springy", "sprint", "sprite",
            "sprout", "spruce", "sprung", "spry", "spud", "spume", "spun", "spunk", "spunky", "spur",
            "spurn", "spurt", "squad", "squalid", "squall", "squalor", "square", "squash", "squat",
            "squawk", "squeak", "squeal", "squeeze", "squelch", "squid", "squint", "squire", "squirm",
            "squirt", "squish", "stab", "stable", "stack", "stadium", "staff", "stag", "stage",
            "stagger", "stagy", "staid", "stain", "stair", "stake", "stale", "stalk", "stall",
            "stamen", "stamina", "stammer", "stamp", "stance", "stanch", "stand", "stank", "stanza",
            "staple", "stapler", "star", "starch", "starchy", "stardom", "stare", "stark", "starry",
            "start", "starter", "startle", "starve", "stash", "state", "stately", "static", "station",
            "statue", "stature", "status", "statute", "staunch", "stave", "stay", "stead", "steady",
            "steak", "steal", "stealth", "steam", "steamer", "steamy", "steed", "steel", "steely",
            "steep", "steepen", "steeple", "steer", "stellar", "stem", "stench", "stencil", "step",
            "steppe", "stereo", "sterile", "stern", "sternly", "stew", "steward", "stick", "sticker",
            "sticky", "stiff", "stiffen", "stiffly", "stifle", "stigma", "stile", "stiletto", "still",
            "stilt", "stilted", "sting", "stinger", "stingy", "stink", "stint", "stipend", "stir",
            "stirrup", "stitch", "stock", "stocky", "stodgy", "stoic", "stoke", "stole", "stolen",
            "stolid", "stomach", "stomp", "stone", "stony", "stood", "stool", "stoop", "stop",
            "stopper", "storage", "store", "stork", "storm", "stormy", "story", "stout", "stove",
            "stow", "straddle", "strafe", "strain", "strait", "strand", "strange", "strap", "strata",
            "straw", "stray", "streak", "stream", "street", "stress", "stretch", "strew", "strewn",
            "strict", "stride", "strife", "strike", "striker", "string", "stringy", "strip", "stripe",
            "striped", "strive", "striven", "strobe", "strode", "stroke", "stroll", "strong", "strop",
            "strove", "struck", "strung", "strut", "stub", "stubble", "stubby", "stucco", "stuck",
            "stud", "student", "studio", "study", "stuff", "stuffy", "stumble", "stump", "stumpy",
            "stun", "stung", "stunk", "stunt", "stupefy", "stupid", "stupor", "sturdy", "stutter",
            "style", "stylish", "stylist", "stylus", "suave", "subdue", "subject", "sublime",
            "submit", "subside", "subsidy", "subtle", "subtly", "suburb", "subvert", "subway",
            "succeed", "success", "succumb", "such", "suck", "sucker", "suckle", "suction", "sudden",
            "suds", "suede", "suet", "suffer", "suffice", "suffix", "sugar", "sugary", "suggest",
            "suit", "suite", "suitor", "sulk", "sulky", "sullen", "sully", "sulfur", "sultan",
            "sultry", "sumac", "summary", "summer", "summit", "summon", "sumo", "sunbeam", "sunburn",
            "sundae", "sunday", "sunder", "sundial", "sundown", "sundry", "sung", "sunk", "sunken",
            "sunless", "sunlit", "sunny", "sunrise", "sunset", "suntan", "super", "superb", "supper",
            "supple", "supply", "support", "suppose", "supreme", "sure", "surely", "surf", "surface",
            "surfer", "surge", "surgeon", "surgery", "surly", "surmise", "surname", "surpass",
            "surplus", "surreal", "survey", "survive", "sushi", "suspect", "suspend", "sustain",
            "suture", "swab", "swaddle", "swag", "swagger", "swallow", "swam", "swami", "swamp",
            "swampy", "swan", "swank", "swanky", "swap", "swarm", "swarthy", "swash", "swat", "swatch",
            "swath", "swathe", "sway", "swear", "sweat", "sweater", "sweaty", "swede", "swedish",
            "sweep", "sweet", "sweeten", "sweetly", "swell", "swelter", "swept", "swerve", "swift",
            "swiftly", "swig", "swill", "swim", "swimmer", "swindle", "swine", "swing", "swipe",
            "swirl", "swish", "swiss", "switch", "swivel", "swollen", "swoon", "swoop", "swoosh",
            "sword", "swore", "sworn", "swung", "sycamore", "symbol", "symphony", "symptom", "sync",
            "synod", "synonym", "syntax", "synth", "syphon", "syringe", "syrup", "system", "tabby",
            "table", "tablet", "tabloid", "taboo", "tabular", "tacit", "tack", "tackle", "tacky",
            "taco", "tact", "tactful", "tactic", "tactile", "taffy", "tag", "tail", "tailor", "taint",
            "take", "taken", "taker", "talc", "tale", "talent", "talisman", "talk", "talker", "tall",
            "tallow", "tally", "talon", "tamale", "tame", "tamer", "tamp", "tamper", "tandem", "tang",
            "tangent", "tangerine", "tangle", "tango", "tangy", "tank", "tankard", "tanker", "tanner",
            "tannin", "tansy", "tantrum", "tape", "taper", "tapioca", "tapir", "tapped", "tappet",
            "tardy", "target", "tariff", "tarmac", "tarnish", "tarot", "tarp", "tarpon", "tarry",
            "tart", "tartan", "tartar", "tartly", "task", "tassel", "taste", "taster", "tasty",
            "tatter", "tattle", "tattoo", "taught", "taunt", "taupe", "taurus", "taut", "tautly",
            "tavern", "tawdry", "tawny", "taxable", "taxi", "taxicab", "taxon", "teacup", "teak",
            "teal", "team", "teapot", "tear", "tearful", "tease", "teaser", "teat", "tech", "tedious",
            "tedium", "teem", "teen", "teensy", "teeth", "teethe", "teflon", "telecom", "telepath",
            "tell", "teller", "telly", "temp", "temper", "tempera", "tempest", "temple", "tempo",
            "tempt", "tempter", "tenable", "tenant", "tend", "tender", "tendon", "tendril", "tenet",
            "tennis", "tenor", "tense", "tensely", "tensile", "tension", "tensor", "tent", "tenth",
            "tenuous", "tenure", "tepee", "tepid", "tequila", "term", "termite", "tern", "terrace",
            "terrain", "terrier", "terrify", "terror", "terse", "tersely", "test", "tester", "testify",
            "testy", "tetanus", "tether", "tetra", "text", "textile", "texture", "thai", "than",
            "thank", "thanks", "that", "thatch", "thaw", "theater", "theatre", "theft", "their",
            "theirs", "theism", "them", "theme", "then", "thence", "theory", "therapy", "there",
            "thereby", "thermal", "thermos", "these", "thesis", "theta", "they", "thick", "thicken",
            "thicket", "thickly", "thief", "thieve", "thigh", "thimble", "thin", "thine", "thing",
            "think", "thinker", "thinly", "third", "thirst", "thirsty", "thirty", "this", "thistle",
            "thither", "thong", "thorax", "thorn", "thorny", "thorough", "those", "thou", "though",
            "thought", "thrall", "thrash", "thread", "threat", "three", "thresh", "threw", "thrice",
            "thrift", "thrifty", "thrill", "thrive", "thriven", "throat", "throb", "throes", "throne",
            "throng", "throttle", "through", "throw", "thrown", "thru", "thrum", "thrush", "thrust",
            "thud", "thug", "thumb", "thump", "thunder", "thus", "thwack", "thwart", "thyme",
            "thyroid", "tiara", "tibia", "tick", "ticker", "ticket", "tickle", "tidal", "tidbit",
            "tide", "tidings", "tidy", "tier", "tiff", "tiger", "tight", "tighten", "tightly",
            "tigress", "tilde", "tile", "tiler", "till", "tiller", "tilt", "timber", "timbre", "time",
            "timely", "timer", "timid", "timidly", "timing", "tinder", "tine", "tinge", "tingle",
            "tinker", "tinkle", "tinny", "tinsel", "tint", "tiny", "tipi", "tipper", "tipple", "tipsy",
            "tiptoe", "tirade", "tire", "tired", "tissue", "titan", "titanic", "tithe", "title",
            "titled", "titter", "tizzy", "toad", "toast", "toaster", "toasty", "tobacco", "today",
            "toddle", "toddler", "toddy", "toffee", "tofu", "toga", "toggle", "toil", "toilet",
            "token", "tokyo", "told", "toll", "tomato", "tomb", "tomcat", "tome", "tomtom", "tonal",
            "tone", "toner", "tongs", "tongue", "tonic", "tonight", "tonnage", "tonsil", "took",
            "tool", "toolbar", "toolkit", "toot", "tooth", "toothy", "topaz", "topic", "topical",
            "topple", "topsoil", "toque", "torah", "torch", "tore", "torment", "torn", "tornado",
            "torpedo", "torpid", "torpor", "torque", "torrent", "torrid", "torso", "tort", "torte",
            "tortilla", "torture", "tory", "toss", "total", "totally", "tote", "totem", "totter",
            "toucan", "touch", "touchy", "tough", "toughen", "toupee", "tour", "tourism", "tourist",
            "tousle", "tout", "toward", "towards", "towel", "tower", "town", "toxic", "toxin",
            "trace", "tracer", "trachea", "track", "tracker", "tract", "tractor", "trade", "trader",
            "traffic", "tragedy", "tragic", "trail", "trailer", "train", "trainee", "trainer", "trait",
            "traitor", "tram", "tramp", "trample", "trance", "transit", "trash", "trashy", "trauma",
            "travel", "trawl", "trawler", "tray", "tread", "treason", "treat", "treaty", "treble",
            "tree", "trefoil", "trek", "trellis", "tremble", "tremor", "trench", "trend", "trendy",
            "tress", "trestle", "triad", "trial", "tribal", "tribe", "tribute", "trice", "trick",
            "trickle", "tricky", "trident", "trifle", "trigger", "trill", "trilogy", "trim", "trimly",
            "trimmer", "trinity", "trinket", "trio", "trip", "tripe", "triple", "triplet", "tripod",
            "trite", "triumph", "trivia", "trivial", "trod", "trodden", "troll", "trolley", "trollop",
            "tromp", "troop", "trooper", "trophy", "tropic", "trot", "trotter", "trouble", "trough",
            "trounce", "troupe", "trouser", "trout", "trove", "trowel", "truancy", "truant", "truce",
            "truck", "trucker", "trudge", "true", "truffle", "truism", "truly", "trump", "trumpet",
            "trunk", "truss", "trust", "trustee", "trusty", "truth", "try", "tryst", "tsar", "tsunami",
            "tuba", "tubal", "tubby", "tube", "tuber", "tubing", "tubular", "tuck", "tucker", "tudor",
            "tuesday", "tuft", "tufted", "tugboat", "tuition", "tulip", "tulle", "tumble", "tumbler",
            "tummy", "tumor", "tumour", "tumult", "tuna", "tundra", "tune", "tuner", "tunic", "tunnel",
            "turban", "turbid", "turbine", "turbo", "turbot", "turf", "turgid", "turkey", "turkish",
            "turmoil", "turn", "turner", "turnip", "turnkey", "turnout", "turret", "turtle", "tuscan",
            "tusk", "tussle", "tutor", "tutu", "tuxedo", "twaddle", "twain", "twang", "tweak", "tweed",
            "tweedy", "tweet", "tweeter", "tweeze", "twelfth", "twelve", "twenty", "twerp", "twice",
            "twiddle", "twig", "twilight", "twill", "twin", "twine", "twinge", "twinkle", "twirl",
            "twist", "twister", "twit", "twitch", "twitter", "twofold", "tycoon", "tyke", "tympani",
            "type", "typhoid", "typhoon", "typhus", "typical", "typify", "typing", "typist", "typo",
            "tyranny", "tyrant", "tyro", "tzar", "udder", "ugly", "ukulele", "ulcer", "ulna", "ultra",
            "umber", "umbra", "umlaut", "umpire", "unable", "unarmed", "unaware", "unbend", "unborn",
            "unbox", "unbutton", "uncanny", "uncle", "unclear", "uncoil", "uncook", "uncork", "uncover",
            "uncut", "undead", "under", "undergo", "undid", "undo", "undone", "undue", "unduly",
            "undying", "unearth", "unease", "uneasy", "uneaten", "uneven", "unfair", "unfed", "unfit",
            "unfold", "unfurl", "ungodly", "unhappy", "unheard", "unhinge", "unholy", "unhook",
            "unicorn", "unify", "union", "unique", "unison", "unit", "unite", "united", "unity",
            "unjust", "unkempt", "unkind", "unknown", "unlace", "unlatch", "unless", "unlike",
            "unlit", "unload", "unlock", "unlucky", "unmade", "unmask", "unmet", "unmoved", "unnamed",
            "unnerve", "unpack", "unpaid", "unplug", "unread", "unreal", "unrest", "unripe", "unroll",
            "unruly", "unsafe", "unsaid", "unseal", "unseat", "unseen", "unset", "unshod", "unsnap",
            "unsound", "unspent", "unspun", "unstick", "unstop", "unstrap", "unstuck", "unsung",
            "unsure", "untamed", "untidy", "untie", "until", "untold", "untried", "untrue", "unused",
            "unusual", "unveil", "unwary", "unwed", "unwell", "unwieldy", "unwind", "unwise",
            "unwitting", "unwrap", "unzip", "upbeat", "upbring", "upcast", "update", "upend",
            "upgrade", "upheaval", "upheld", "uphill", "uphold", "upkeep", "upland", "uplift",
            "upload", "upon", "upper", "uppity", "upright", "uprise", "uproar", "uproot", "upset",
            "upshot", "upside", "upstage", "upstart", "upstate", "upsurge", "upswing", "uptake",
            "uptight", "uptown", "upturn", "upward", "upwards", "upwind", "uranium", "uranus",
            "urban", "urbane", "urchin", "urea", "urge", "urgency", "urgent", "urinal", "urinary",
            "urine", "usable", "usage", "use", "useful", "useless", "user", "usher", "usual",
            "usually", "usurp", "usury", "utensil", "uterine", "uterus", "utility", "utilize",
            "utmost", "utopia", "utopian", "utter", "utterly", "uvula", "vacant", "vacate", "vaccine",
            "vacuum", "vagary", "vague", "vaguely", "vain", "vainly", "valance", "vale", "valet",
            "valiant", "valid", "valley", "valor", "valour", "valse", "value", "valued", "valuer",
            "valve", "vamp", "vampire", "vandal", "vane", "vanguard", "vanilla", "vanish", "vanity",
            "vantage", "vapid", "vapor", "vapour", "variant", "variety", "various", "varnish",
            "varsity", "vary", "vascular", "vase", "vassal", "vast", "vastly", "vat", "vault",
            "vaunt", "veal", "vector", "veer", "vegan", "veggie", "vehicle", "veil", "vein", "velcro",
            "vellum", "velour", "velvet", "velvety", "venal", "vend", "vender", "vendor", "veneer",
            "venial", "venison", "venom", "vent", "venture", "venue", "venus", "veranda", "verb",
            "verbal", "verbose", "verdant", "verdict", "verge", "verify", "verily", "verity",
            "vermin", "vermouth", "vernier", "versa", "verse", "version", "verso", "versus", "vertex",
            "vertigo", "verve", "very", "vesper", "vessel", "vest", "vestal", "vestibule", "vestige",
            "vestry", "vet", "vetch", "veteran", "veto", "vex", "viable", "viaduct", "vial", "viand",
            "vibe", "vibrant", "vibrate", "vicar", "vice", "viceroy", "vicious", "victim", "victor",
            "victory", "video", "vie", "view", "viewer", "vigil", "vignette", "vigor", "vigour",
            "viking", "vile", "vilify", "villa", "village", "villain", "vim", "vine", "vinegar",
            "vineyard", "vino", "vintage", "vintner", "vinyl", "viol", "viola", "violate", "violent",
            "violet", "violin", "viper", "viral", "vireo", "virgin", "virgo", "virile", "virtual",
            "virtue", "virus", "visa", "visage", "viscera", "viscid", "viscount", "viscous", "vise",
            "visible", "visibly", "vision", "visit", "visitor", "visor", "vista", "visual", "vital",
            "vitally", "vitamin", "viva", "vivid", "vividly", "vixen", "vizier", "vocab", "vocal",
            "vocally", "vodka", "vogue", "voice", "void", "voila", "voile", "volatile", "volcano",
            "vole", "volley", "volt", "voltage", "volume", "vomit", "voodoo", "vortex", "votary",
            "vote", "voter", "votive", "vouch", "voucher", "vow", "vowel", "voyage", "voyager",
            "voyeur", "vulcan", "vulgar", "vulture", "vulva", "vying", "wack", "wacky", "wad",
            "waddle", "wade", "wader", "wafer", "waffle", "waft", "wage", "wager", "waggle", "wagon",
            "waif", "wail", "wain", "waist", "wait", "waiter", "waive", "waiver", "wake", "wakeful",
            "waken", "wale", "walk", "walker", "wall", "wallaby", "wallet", "wallop", "wallow",
            "walnut", "walrus", "waltz", "wampum", "wan", "wand", "wander", "wane", "wangle", "want",
            "wanton", "wapiti", "war", "warble", "warbler", "ward", "warden", "warder", "ware",
            "warfare", "warily", "warlike", "warlock", "warlord", "warm", "warmer", "warmly", "warmth",
            "warn", "warning", "warp", "warrant", "warren", "warrior", "wart", "wartime", "warty",
            "wary", "wash", "washer", "washout", "washy", "wasp", "waspish", "wassail", "waste",
            "waster", "watch", "watcher", "water", "watery", "watt", "wattage", "wattle", "wave",
            "waver", "wavy", "wax", "waxen", "waxy", "wayfarer", "waylaid", "waylay", "wayside",
            "wayward", "weak", "weaken", "weakly", "weal", "wealth", "wealthy", "wean", "weapon",
            "wear", "wearer", "wearily", "weary", "weasel", "weather", "weave", "weaver", "web",
            "webbed", "webbing", "webdav", "webcam", "weblog", "website", "wed", "wedding", "wedge",
            "wedlock", "weed", "weedy", "week", "weekday", "weekend", "weekly", "weenie", "weep",
            "weepy", "weevil", "weft", "weigh", "weight", "weighty", "weir", "weird", "weirdo",
            "welcome", "weld", "welder", "welfare", "welkin", "well", "welsh", "welt", "welter",
            "wench", "wend", "went", "wept", "were", "west", "western", "wet", "wetland", "wetness",
            "whack", "whacky", "whale", "whaler", "wham", "whammy", "wharf", "what", "wheal", "wheat",
            "wheedle", "wheel", "wheeler", "wheeze", "wheezy", "whelk", "whelm", "whelp", "when",
            "whence", "where", "whereby", "wherein", "wherry", "whet", "whether", "whew", "whey",
            "which", "whiff", "whig", "while", "whilst", "whim", "whimper", "whimsy", "whine",
            "whinny", "whiny", "whip", "whippet", "whir", "whirl", "whirr", "whisk", "whisker",
            "whiskey", "whisky", "whisper", "whist", "whistle", "whit", "white", "whiten", "whither",
            "whiting", "whitish", "whittle", "whiz", "whizz", "who", "whoa", "whoever", "whole",
            "wholly", "whom", "whoop", "whoosh", "whop", "whopper", "whore", "whorl", "whose", "why",
            "wick", "wicked", "wicker", "wicket", "wide", "widely", "widen", "wider", "widgeon",
            "widget", "widow", "widower", "width", "wield", "wiener", "wienie", "wife", "wifely",
            "wig", "wigeon", "wiggle", "wiggly", "wight", "wigwam", "wild", "wildcat", "wildly",
            "wile", "will", "willful", "willing", "willow", "willowy", "wilt", "wily", "wimp",
            "wimple", "wimpy", "win", "wince", "winch", "wind", "windbag", "winder", "window", "windy",
            "wine", "winery", "wing", "winged", "winger", "wink", "winker", "winkle", "winner",
            "winnow", "wino", "winsome", "winter", "wintry", "winy", "wipe", "wiper", "wire", "wired",
            "wiry", "wisdom", "wise", "wisely", "wish", "wishful", "wisp", "wispy", "wistful", "wit",
            "witch", "with", "withal", "wither", "within", "without", "witless", "witness", "witted",
            "wittily", "witty", "wives", "wizard", "wizen", "wizened", "woad", "wobble", "wobbly",
            "woe", "woeful", "wok", "woke", "woken", "wold", "wolf", "wolfish", "woman", "womanly",
            "womb", "wombat", "women", "won", "wonder", "wonk", "wonky", "wont", "wonted", "woo",
            "wood", "woodcut", "wooden", "woody", "wooer", "woof", "woofer", "wool", "woolen",
            "woollen", "woolly", "wooly", "woozy", "word", "wording", "wordy", "wore", "work",
            "workday", "worker", "workout", "world", "worldly", "worm", "wormy", "worn", "worrier",
            "worry", "worse", "worsen", "worship", "worst", "worsted", "worth", "worthy", "would",
            "wound", "wove", "woven", "wow", "wrack", "wraith", "wrangle", "wrap", "wrapper", "wrasse",
            "wrath", "wreak", "wreath", "wreathe", "wreck", "wrecker", "wren", "wrench", "wrest",
            "wrestle", "wretch", "wriggle", "wring", "wringer", "wrinkle", "wrinkly", "wrist", "writ",
            "write", "writer", "writhe", "written", "wrong", "wrongly", "wrote", "wroth", "wrought",
            "wrung", "wry", "wryly", "wurst", "wuss", "wussy", "xylem", "yacht", "yahoo", "yak",
            "yam", "yammer", "yank", "yankee", "yap", "yard", "yardage", "yarn", "yarrow", "yashmak",
            "yaw", "yawl", "yawn", "yea", "yeah", "year", "yearly", "yearn", "yeast", "yeasty",
            "yell", "yellow", "yelp", "yen", "yeoman", "yep", "yes", "yet", "yeti", "yew", "yiddish",
            "yield", "yip", "yippee", "yodel", "yoga", "yogi", "yogurt", "yoke", "yokel", "yolk",
            "yon", "yonder", "yore", "you", "young", "your", "yours", "youth", "yowl", "yucca",
            "yuck", "yucky", "yule", "yummy", "yup", "yuppie", "yurt", "zany", "zap", "zapper",
            "zeal", "zealot", "zealous", "zebra", "zebu", "zen", "zenith", "zephyr", "zero", "zest",
            "zestful", "zesty", "zeta", "zigzag", "zilch", "zillion", "zinc", "zing", "zinger",
            "zinnia", "zip", "zipper", "zippy", "zircon", "zither", "ziti", "zodiac", "zombie",
            "zonal", "zone", "zonked", "zoo", "zoology", "zoom", "zucchini", "zulu"
        )
    }

    private data class WordToken(
        val leadingPunct: String,
        val core: String,
        val trailingPunct: String
    ) {
        val lowerCore: String = core.lowercase()
        fun render(): String = "$leadingPunct$core$trailingPunct"
    }

    private data class CharSplitCandidate(
        val segments: List<String>,
        val internalScore: Int
    )

    private data class BeamKey(
        val prev1: String,
        val prevBonded: Boolean,
        val pendingMergeBonus: Boolean
    )

    private class BeamState(
        val prev2: String,
        val prev1: String,
        val prevBonded: Boolean,
        val pendingMergeBonus: Boolean,
        val score: Int,
        val backPtr: BeamState?,
        val srcStart: Int,
        val srcEnd: Int,
        val emitted: List<String>,
        val isBaselinePath: Boolean
    )

    private data class ClauseStep(
        val srcStart: Int,
        val srcEnd: Int,
        val emitted: List<String>,
        val changed: Boolean
    )

    /**
     * Convenience entry point returning only the repaired string.
     */
    fun fix(rawText: String, protectedProperNouns: Collection<String> = emptyList()): String {
        return fixText(rawText, protectedProperNouns).cleanedText
    }

    /**
     * Repairs broken/slid Vietnamese spaces across an entire paragraph or chapter text
     * using full clause-level semantic context.
     */
    fun fixText(
        rawText: String,
        protectedProperNouns: Collection<String> = emptyList()
    ): SyllableFixResult {
        if (rawText.isBlank() || !dict.isLoaded) {
            return SyllableFixResult(rawText, 0, 0, 0, emptyList())
        }

        val nfc = if (Normalizer.isNormalized(rawText, Normalizer.Form.NFC)) {
            rawText
        } else {
            Normalizer.normalize(rawText, Normalizer.Form.NFC)
        }

        val protectedWords = buildProtectedWordSet(protectedProperNouns)
        val tokens = tokenize(nfc)
        if (tokens.isEmpty()) {
            return SyllableFixResult(nfc, 0, 0, 0, emptyList())
        }

        val outputTokens = ArrayList<WordToken>(tokens.size)
        var slidingFixCount = 0
        var mergeFixCount = 0

        var idx = 0
        while (idx < tokens.size) {
            val first = tokens[idx]
            if (!isEligibleVietnameseCore(first.core, first.lowerCore, protectedWords) ||
                isProtectedAcronym(tokens, idx) ||
                isMidSentenceProperNoun(tokens, idx) ||
                isProtectedSentenceStartForeignName(tokens, idx)
            ) {
                outputTokens.add(first)
                idx++
                continue
            }

            // Collect one maximal contiguous punctuation-free, case-consistent Vietnamese clause
            val clauseEnd = findClauseEnd(tokens, idx, protectedWords)
            val clauseTokens = tokens.subList(idx, clauseEnd)

            val (directMergedClause, directMerges) = mergeDirectInvalidFragments(clauseTokens)
            mergeFixCount += directMerges

            if (!clauseNeedsAnalysis(directMergedClause)) {
                outputTokens.addAll(directMergedClause)
                idx = clauseEnd
                continue
            }

            val clauseResult = optimizeClause(directMergedClause)
            outputTokens.addAll(clauseResult.tokens)
            slidingFixCount += clauseResult.slidingFixes
            mergeFixCount += clauseResult.mergeFixes
            idx = clauseEnd
        }

        val totalFixes = slidingFixCount + mergeFixCount
        val reasons = buildList {
            if (slidingFixCount > 0) add("Sửa lỗi trượt khoảng trắng theo ngữ cảnh câu (Viterbi DP)")
            if (mergeFixCount > 0) add("Ghép từ tiếng Việt bị tách theo ngữ cảnh câu (Viterbi DP)")
        }

        val output = if (totalFixes > 0) {
            outputTokens.joinToString(" ") { it.render() }
        } else {
            nfc
        }

        return SyllableFixResult(
            cleanedText = output,
            fixCount = totalFixes,
            slidingSpaceFixes = slidingFixCount,
            mergeFixes = mergeFixCount,
            reasons = reasons
        )
    }

    private data class ClauseOptimizationResult(
        val tokens: List<WordToken>,
        val slidingFixes: Int,
        val mergeFixes: Int
    )

    /**
     * Finds exclusive end index of a maximal contiguous Vietnamese clause starting at [start]:
     * - Never crosses punctuation boundaries (`trailingPunct` / `leadingPunct`).
     * - Never absorbs a mid-clause capitalized token unless part of an ALL-CAPS run
     *   (protects `"khu A"`, `"Chương I"`, proper nouns).
     * - Stops before pure-ASCII ALL-CAPS acronyms (`AI`, `API`, `NASA`, `HTML`, `TP`, `HCM`).
     */
    private fun findClauseEnd(
        tokens: List<WordToken>,
        start: Int,
        protectedWords: Set<String>
    ): Int {
        val firstAllCaps = isAllCaps(tokens[start].core)
        var end = start + 1
        while (end < tokens.size) {
            val prev = tokens[end - 1]
            val next = tokens[end]
            if (prev.trailingPunct.isNotEmpty() || next.leadingPunct.isNotEmpty()) break

            val nextStartsUpper = next.core.firstOrNull()?.isUpperCase() == true
            if (nextStartsUpper && !(firstAllCaps && isAllCaps(next.core))) break

            if (!isEligibleVietnameseCore(next.core, next.lowerCore, protectedWords)) break
            if (isProtectedAcronym(tokens, end)) break
            end++
        }
        return end
    }

    /**
     * Ultra-fast O(M) clean-clause gate: bypasses DP allocations in nanoseconds whenever
     * every syllable in the clause is Tier-1 common and no adjacent pair/triple forms a suspicious
     * merge, lone accented vowel tail, or alternative cut.
     */
    private fun clauseNeedsAnalysis(clause: List<WordToken>): Boolean {
        val m = clause.size
        if (m == 1) {
            val w = clause[0].lowerCore
            return w.length >= 3 && effectiveSyllableScore(w) == OfflineVietnameseDict.SCORE_INVALID_GHOST
        }

        for (i in 0 until m) {
            val w = clause[i].lowerCore
            if (!VietnameseSyllableValidator.isValidSyllable(w) ||
                dict.getSyllableScoreNormalized(w) < OfflineVietnameseDict.SCORE_COMMON ||
                VietnameseSyllableValidator.isSuspiciousLoneAccentedVowel(w)
            ) {
                return true
            }
        }

        // All syllables are valid Tier-1 common: only run DP if an adjacent pair is ambiguous/suspicious
        // (e.g., "xu yên" -> "xuyên") or has an alternative character cut while not a protected compound
        for (i in 0 until m - 1) {
            val a = clause[i].lowerCore
            val b = clause[i + 1].lowerCore
            val pairStatus = VietnameseSyllableValidator.classifyPair(a, b, dict)
            if (pairStatus == VietnameseSyllableValidator.PairStatus.PROTECTED_SEPARATE) continue
            if (pairStatus == VietnameseSyllableValidator.PairStatus.INVALID_FRAGMENT_JOIN ||
                pairStatus == VietnameseSyllableValidator.PairStatus.AMBIGUOUS_SUSPICIOUS
            ) {
                return true
            }

            val combinedLen = a.length + b.length
            if (combinedLen <= MAX_WINDOW_CHARS) {
                val raw = a + b
                if (hasAlternativeFirstCut(raw, a.length)) {
                    return true
                }
            }
        }
        return false
    }

    private fun effectiveSyllableScore(lowerNfc: String): Int {
        if (!VietnameseSyllableValidator.isValidSyllable(lowerNfc)) {
            return OfflineVietnameseDict.SCORE_INVALID_GHOST
        }
        val dictScore = dict.getSyllableScoreNormalized(lowerNfc)
        return dictScore
    }

    /**
     * Direct 1-space fragment merge pass inside a punctuation-clean, case-consistent Vietnamese clause:
     * Cross-checks `OfflineVietnameseDict` (~7,000+ standard Vietnamese syllables) so any adjacent pair
     * `(a, b)` where:
     * 1. `a + b` IS a real standard Vietnamese syllable (`isRealSyllableNormalized`), AND
     * 2. Either token is NOT a valid standard Vietnamese syllable (lone consonant / ghost fragment, e.g.,
     *    `"đ ược"` -> `"được"`, `"ng ười"` -> `"người"`, `"củ a"` -> `"của"`, `"tô i"` -> `"tôi"`,
     *    `"nhi ều"` -> `"nhiều"`, `"đi ểm"` -> `"điểm"`), OR `b == "y"` is a meaningless trailing vowel
     *    after a rare/non-standalone prefix (`"nà y"` -> `"này"`) and is NOT part of a real `y`-compound
     *    (`"lương y"`, `"y học"`, `"y tế"`),
     * is merged immediately while respecting mid-sentence capitalized proper nouns & English guardrails
     * already enforced by `findClauseEnd` and `isEligibleVietnameseCore`.
     */
    private fun mergeDirectInvalidFragments(clause: List<WordToken>): Pair<List<WordToken>, Int> {
        if (clause.size < 2) return clause to 0

        val out = ArrayList<WordToken>(clause.size)
        var merges = 0
        var i = 0
        while (i < clause.size) {
            // Check 3-token split syllables FIRST (e.g., "n ga y" -> "ngay", "n gà y" -> "ngày")
            // so a 2-token prefix merge ("n" + "ga" -> "nga") cannot strand the 3rd fragment ("y").
            if (i + 2 < clause.size) {
                val tokA = clause[i]
                val tokB = clause[i + 1]
                val tokC = clause[i + 2]
                val a = tokA.lowerCore
                val b = tokB.lowerCore
                val c = tokC.lowerCore
                val merged3 = VietnameseSyllableValidator.normalizeTonePlacement(a + b + c)
                val noInternalPunct3 = tokA.trailingPunct.isEmpty() &&
                    tokB.leadingPunct.isEmpty() &&
                    tokB.trailingPunct.isEmpty() &&
                    tokC.leadingPunct.isEmpty()

                if (noInternalPunct3 &&
                    merged3.length <= MAX_SYLLABLE_LEN &&
                    VietnameseSyllableValidator.isValidSyllable(merged3) &&
                    dict.isRealSyllableNormalized(merged3) &&
                    dict.getSyllableScoreNormalized(merged3) >= OfflineVietnameseDict.SCORE_COMMON
                ) {
                    val scoreA = effectiveSyllableScore(a)
                    val scoreB = effectiveSyllableScore(b)
                    val scoreC = effectiveSyllableScore(c)
                    val hasInvalid3 = scoreA <= OfflineVietnameseDict.SCORE_INVALID_GHOST ||
                        scoreB <= OfflineVietnameseDict.SCORE_INVALID_GHOST ||
                        scoreC <= OfflineVietnameseDict.SCORE_INVALID_GHOST
                    val noProtectedBigram3 = dict.getBigramBonusNormalized(a, b) == 0 &&
                        dict.getBigramBonusNormalized(b, c) == 0 &&
                        "$a $b" !in VietnameseSyllableValidator.PROTECTED_WORD_PAIRS &&
                        "$b $c" !in VietnameseSyllableValidator.PROTECTED_WORD_PAIRS

                    if (hasInvalid3 && noProtectedBigram3) {
                        val replacement = buildReplacementTokens(listOf(tokA, tokB, tokC), listOf(merged3))
                        out.addAll(replacement)
                        merges++
                        i += 3
                        continue
                    }
                }
            }

            if (i + 1 < clause.size) {
                val tokA = clause[i]
                val tokB = clause[i + 1]
                val a = tokA.lowerCore
                val b = tokB.lowerCore
                val prevLower = out.lastOrNull()?.lowerCore
                val nextLower = clause.getOrNull(i + 2)?.lowerCore
                val rawMerged = VietnameseSyllableValidator.normalizeTonePlacement(a + b)
                val merged = if (a == "đin" && b == "h") {
                    resolveBrokenDinhTone(prevLower, nextLower)
                } else {
                    rawMerged
                }
                val mergedValid = merged.length <= MAX_SYLLABLE_LEN &&
                    VietnameseSyllableValidator.isValidSyllable(merged) &&
                    dict.isRealSyllableNormalized(merged)

                if (mergedValid && tokA.trailingPunct.isEmpty() && tokB.leadingPunct.isEmpty()) {
                    val scoreA = effectiveSyllableScore(a)
                    val scoreB = effectiveSyllableScore(b)
                    val mergedScore = dict.getSyllableScoreNormalized(merged)
                    val isProtectedPair = "$a $b" in VietnameseSyllableValidator.PROTECTED_WORD_PAIRS ||
                        dict.getBigramBonusNormalized(a, b) > 0

                    val hasInvalidOrGhostPiece = scoreA <= OfflineVietnameseDict.SCORE_INVALID_GHOST ||
                        scoreB <= OfflineVietnameseDict.SCORE_INVALID_GHOST ||
                        VietnameseSyllableValidator.hasNoVowel(a) ||
                        VietnameseSyllableValidator.hasNoVowel(b)

                    val isMeaninglessTrailingY = !isProtectedPair &&
                        b == "y" &&
                        scoreA <= OfflineVietnameseDict.SCORE_RARE_VALID &&
                        mergedScore >= OfflineVietnameseDict.SCORE_COMMON &&
                        (nextLower == null || nextLower !in Y_COMPOUND_RIGHT_WORDS)

                    // Isolated / unbonded complex-glide 2-token split (e.g., standalone "xu yên" -> "xuyên",
                    // "đi xu yên rừng" -> "đi xuyên rừng") while strictly protecting bonded pairs
                    // ("đồng xu yên tĩnh", "xu yên bình").
                    val isUnbondedComplexGlideSplit = !isProtectedPair &&
                        mergedScore >= OfflineVietnameseDict.SCORE_COMMON &&
                        isComplexGlideSplitPair(a, b) &&
                        (prevLower == null || dict.getBigramBonusNormalized(prevLower, a) == 0) &&
                        (nextLower == null || dict.getBigramBonusNormalized(b, nextLower) == 0)

                    if (!isProtectedPair && (hasInvalidOrGhostPiece || isMeaninglessTrailingY || isUnbondedComplexGlideSplit)) {
                        val replacement = buildReplacementTokens(listOf(tokA, tokB), listOf(merged))
                        out.addAll(replacement)
                        merges++
                        i += 2
                        continue
                    }
                }
            }
            out.add(clause[i])
            i++
        }
        return out to merges
    }

    /**
     * Resolves the canonical tone when broken `"đin" + "h"` is merged:
     * - Respects left/right context bigrams (`"cây đinh"`, `"gia đình"`, `"đỉnh núi"`, `"đính kèm"`, `"quyết định"`).
     * - Defaults to `"định"` when standalone (since OCR baseline clipping drops the heavy underdot `.` on `"định"`).
     */
    private fun resolveBrokenDinhTone(prevLower: String?, nextLower: String?): String {
        val candidates = listOf("định", "đinh", "đình", "đỉnh", "đính")
        var bestWord = "định"
        var bestBonus = 0
        for (cand in candidates) {
            var bonus = 0
            if (prevLower != null && dict.getBigramBonusNormalized(prevLower, cand) > 0) {
                bonus += OfflineVietnameseDict.BIGRAM_BONUS
            }
            if (nextLower != null && dict.getBigramBonusNormalized(cand, nextLower) > 0) {
                bonus += OfflineVietnameseDict.BIGRAM_BONUS
            }
            if (bonus > bestBonus) {
                bestBonus = bonus
                bestWord = cand
            }
        }
        return bestWord
    }

    /**
     * Identifies an unbonded 2-word split right across a Vietnamese glide-vowel boundary
     * (e.g., `"xu" + "yên"` -> `"xuyên"`, `"ho" + "àn"` -> `"hoàn"`, `"to" + "àn"` -> `"toàn"`).
     */
    private fun isComplexGlideSplitPair(a: String, b: String): Boolean {
        if (a.length < 2 || b.length < 2) return false
        val lastA = a.last()
        if (lastA != 'u' && lastA != 'o' && lastA != 'i') return false
        val firstB = b.first()
        val startsWithVowel = firstB in "aàáảãạăằắẳẵặâầấẩẫậeèéẻẽẹêềếểễệiìíỉĩịoòóỏõọôồốổỗộơờớởỡợuùúủũụưừứửữựyỳýỷỹỵ"
        if (!startsWithVowel) return false
        // Require `a` to be toneless (glide cannot carry tone before an open vowel nucleus)
        for (ch in a) {
            if (ch in "àáảãạằắẳẵặầấẩẫậèéẻẽẹềếểễệìíỉĩịòóỏõọồốổỗộờớởỡợùúủũụừứửữựỳýỷỹỵ") return false
        }
        return true
    }

    /**
     * Whole-Clause Beam Viterbi DP across token positions `0..M`.
     * Evaluates keep (1->1), fused split (1->2..3), merge (2->1), and 2/3-token re-segmentation
     * simultaneously across the entire clause, then verifies every edited span meets `MIN_SCORE_GAIN`.
     */
    private fun optimizeClause(clause: List<WordToken>): ClauseOptimizationResult {
        val m = clause.size
        val words = Array(m) { clause[it].lowerCore }
        val wordScores = IntArray(m) { effectiveSyllableScore(words[it]) }

        // beam[pos] holds the surviving BeamStates ending at source token index `pos`
        val beam = Array<HashMap<BeamKey, BeamState>>(m + 1) { HashMap(16) }
        val startState = BeamState(
            prev2 = "",
            prev1 = "",
            prevBonded = false,
            pendingMergeBonus = false,
            score = 0,
            backPtr = null,
            srcStart = 0,
            srcEnd = 0,
            emitted = emptyList(),
            isBaselinePath = true
        )
        beam[0][BeamKey("", false, false)] = startState

        for (pos in 0 until m) {
            val currentStates = selectTopBeamStates(beam[pos])
            if (currentStates.isEmpty()) continue

            val w0 = words[pos]
            val s0 = wordScores[pos]

            // Transition 1: Keep token as-is (1 -> 1)
            val keepList = listOf(w0)
            for (st in currentStates) {
                advanceAndInsert(
                    beam = beam,
                    from = st,
                    srcStart = pos,
                    srcEnd = pos + 1,
                    emitted = keepList,
                    isUnlinkedTier1Merge = false,
                    preservesBaseline = st.isBaselinePath
                )
            }

            // Transition 2: Split fused invalid token (1 -> 2..3), e.g., "ýtới" -> "ý tới"
            // Guard: pure-ASCII capitalized tokens (e.g., sentence-initial foreign names "Kira", "Naruto", "Sasuke")
            // are only split if the resulting segments form a real Vietnamese compound bigram.
            if (s0 == OfflineVietnameseDict.SCORE_INVALID_GHOST && w0.length >= 3 && w0.length <= MAX_WINDOW_CHARS) {
                val origCore = clause[pos].core
                val isCapitalizedPureAscii = origCore.firstOrNull()?.isUpperCase() == true &&
                    origCore.all { it.code < 128 }
                val splits = viterbiCharacterSplits(w0, minSegs = 2, maxSegs = MAX_OUTPUT_SEGMENTS)
                for (cand in splits) {
                    if (isCapitalizedPureAscii) {
                        val hasRealBigram = cand.segments.zipWithNext().any { (p, q) ->
                            dict.getBigramBonusNormalized(p, q) > 0
                        }
                        if (!hasRealBigram) continue
                    }
                    for (st in currentStates) {
                        advanceAndInsert(
                            beam = beam,
                            from = st,
                            srcStart = pos,
                            srcEnd = pos + 1,
                            emitted = cand.segments,
                            isUnlinkedTier1Merge = false,
                            preservesBaseline = false
                        )
                    }
                }
            }

            // Transition 3 & 4: 2-token merge (2 -> 1) and 2-token re-segmentation (2 -> 2..3)
            if (pos + 1 < m) {
                val w1 = words[pos + 1]
                val s1 = wordScores[pos + 1]
                val pairStatus = VietnameseSyllableValidator.classifyPair(w0, w1, dict)
                val bothTier1 = s0 >= OfflineVietnameseDict.SCORE_COMMON && s1 >= OfflineVietnameseDict.SCORE_COMMON
                val isProtectedPair = pairStatus == VietnameseSyllableValidator.PairStatus.PROTECTED_SEPARATE
                val raw2 = w0 + w1

                // 3a. Direct 2 -> 1 merge:
                // - Phonotactic invalid-fragment join (e.g. "ng ày" -> "ngày", "Ng ười" -> "Người", "th ường" -> "thường")
                // - Ambiguous valid-pair arbitration via Viterbi DP (e.g. "xu yên" -> "xuyên")
                // - Never merges protected independent pairs (e.g. "ba ba", "người ta", "có thể")
                if (!isProtectedPair && raw2.length <= MAX_SYLLABLE_LEN && VietnameseSyllableValidator.isValidSyllable(raw2)) {
                    val mergedScore = dict.getSyllableScoreNormalized(raw2)
                    val allowedMerge = when (pairStatus) {
                        VietnameseSyllableValidator.PairStatus.INVALID_FRAGMENT_JOIN -> true
                        VietnameseSyllableValidator.PairStatus.AMBIGUOUS_SUSPICIOUS -> {
                            mergedScore >= OfflineVietnameseDict.SCORE_COMMON
                        }
                        else -> !bothTier1 && mergedScore > OfflineVietnameseDict.SCORE_INVALID_GHOST
                    }
                    if (allowedMerge) {
                        val mergedList = listOf(raw2)
                        val isUnlinkedTier1Merge = bothTier1 &&
                            pairStatus == VietnameseSyllableValidator.PairStatus.AMBIGUOUS_SUSPICIOUS &&
                            mergedScore >= OfflineVietnameseDict.SCORE_COMMON
                        for (st in currentStates) {
                            advanceAndInsert(
                                beam = beam,
                                from = st,
                                srcStart = pos,
                                srcEnd = pos + 2,
                                emitted = mergedList,
                                isUnlinkedTier1Merge = isUnlinkedTier1Merge,
                                preservesBaseline = false
                            )
                        }
                    }
                }

                // 3b. 2 -> 2..3 character re-segmentation (e.g., "cóm ột" -> "có một", "ýt ới" -> "ý tới")
                // Guard: when both input tokens are already valid real syllables (Tier-1 or Tier-3, e.g. "chuối này"),
                // never inflate 2 -> 3 words and require all resulting segments to be Tier-1 common
                // (prevents splitting valid words like "này" -> "nà y" or "hãy" -> "hã y").
                val bothValid = s0 >= OfflineVietnameseDict.SCORE_RARE_VALID && s1 >= OfflineVietnameseDict.SCORE_RARE_VALID
                if (raw2.length in 3..MAX_WINDOW_CHARS && !isProtectedPair) {
                    if (!bothTier1 || hasAlternativeFirstCut(raw2, w0.length)) {
                        val maxSegsForPair = if (bothValid) 2 else MAX_OUTPUT_SEGMENTS
                        val splits2 = viterbiCharacterSplits(raw2, minSegs = 2, maxSegs = maxSegsForPair)
                        for (cand in splits2) {
                            if (cand.segments.size == 2 && cand.segments[0] == w0 && cand.segments[1] == w1) continue
                            if (bothValid && cand.segments.any { dict.getSyllableScoreNormalized(it) < OfflineVietnameseDict.SCORE_COMMON }) {
                                continue
                            }
                            for (st in currentStates) {
                                advanceAndInsert(
                                    beam = beam,
                                    from = st,
                                    srcStart = pos,
                                    srcEnd = pos + 2,
                                    emitted = cand.segments,
                                    isUnlinkedTier1Merge = false,
                                    preservesBaseline = false
                                )
                            }
                        }
                    }
                }
            }

            // Transition 5: 3-token sliding-window re-segmentation (3 -> 1..3),
            // e.g., "nữ anh ững" -> "nữa những", "n gà y" -> "ngày", "khó co à" -> "khóc òa"
            if (pos + 2 < m) {
                val w1 = words[pos + 1]
                val w2 = words[pos + 2]
                val s1 = wordScores[pos + 1]
                val s2 = wordScores[pos + 2]
                val anyNonCommon = s0 < OfflineVietnameseDict.SCORE_COMMON ||
                    s1 < OfflineVietnameseDict.SCORE_COMMON ||
                    s2 < OfflineVietnameseDict.SCORE_COMMON
                val anySuspiciousLoneVowel = VietnameseSyllableValidator.isSuspiciousLoneAccentedVowel(w0) ||
                    VietnameseSyllableValidator.isSuspiciousLoneAccentedVowel(w1) ||
                    VietnameseSyllableValidator.isSuspiciousLoneAccentedVowel(w2)
                val allThreeValid = s0 >= OfflineVietnameseDict.SCORE_RARE_VALID &&
                    s1 >= OfflineVietnameseDict.SCORE_RARE_VALID &&
                    s2 >= OfflineVietnameseDict.SCORE_RARE_VALID
                val raw3Len = w0.length + w1.length + w2.length
                if ((anyNonCommon || anySuspiciousLoneVowel) && raw3Len in 3..MAX_WINDOW_CHARS) {
                    val raw3 = w0 + w1 + w2
                    val splits3 = viterbiCharacterSplits(raw3, minSegs = 1, maxSegs = MAX_OUTPUT_SEGMENTS)
                    for (cand in splits3) {
                        if (cand.segments.size == 3 &&
                            cand.segments[0] == w0 &&
                            cand.segments[1] == w1 &&
                            cand.segments[2] == w2
                        ) continue
                        if (allThreeValid && cand.segments.any { dict.getSyllableScoreNormalized(it) < OfflineVietnameseDict.SCORE_COMMON }) {
                            continue
                        }
                        for (st in currentStates) {
                            advanceAndInsert(
                                beam = beam,
                                from = st,
                                srcStart = pos,
                                srcEnd = pos + 3,
                                emitted = cand.segments,
                                isUnlinkedTier1Merge = false,
                                preservesBaseline = false
                            )
                        }
                    }
                }
            }
        }

        // Pick best terminal state reaching `m`
        val finalMap = beam[m]
        val bestFinal = finalMap.values.maxByOrNull { it.score }
            ?: return ClauseOptimizationResult(clause, 0, 0)

        val steps = reconstructSteps(bestFinal, words)
        if (steps.none { it.changed }) {
            return ClauseOptimizationResult(clause, 0, 0)
        }

        // Verify each contiguous group of changed steps against the original clause with local+context scoring
        val finalTokens = ArrayList<WordToken>(m)
        var slidingFixes = 0
        var mergeFixes = 0

        var sIdx = 0
        while (sIdx < steps.size) {
            if (!steps[sIdx].changed) {
                val st = steps[sIdx]
                for (k in st.srcStart until st.srcEnd) {
                    finalTokens.add(clause[k])
                }
                sIdx++
                continue
            }

            // Group adjacent changed steps ONLY when they bond via a compound bigram
            // (e.g. "th ường" + "xu yên" -> "thường" + "xuyên"), so an unrelated high-gain edit
            // can never smuggle a noisy neighboring edit past MIN_SCORE_GAIN.
            var gEnd = sIdx + 1
            while (gEnd < steps.size && steps[gEnd].changed) {
                val prevLast = steps[gEnd - 1].emitted.lastOrNull().orEmpty()
                val nextFirst = steps[gEnd].emitted.firstOrNull().orEmpty()
                if (dict.getBigramBonusNormalized(prevLast, nextFirst) > 0) {
                    gEnd++
                } else {
                    break
                }
            }

            val groupAccepted = verifyChangedGroupGain(steps, sIdx, gEnd, words)
            if (groupAccepted) {
                for (k in sIdx until gEnd) {
                    val st = steps[k]
                    val origSlice = clause.subList(st.srcStart, st.srcEnd)
                    val replacement = buildReplacementTokens(origSlice, st.emitted)
                    finalTokens.addAll(replacement)
                    if (replacement.size < origSlice.size) {
                        mergeFixes++
                    } else {
                        slidingFixes++
                    }
                }
            } else {
                // Did not clear MIN_SCORE_GAIN (1500) -> preserve original tokens untouched
                for (k in sIdx until gEnd) {
                    val st = steps[k]
                    for (t in st.srcStart until st.srcEnd) {
                        finalTokens.add(clause[t])
                    }
                }
            }
            sIdx = gEnd
        }

        return ClauseOptimizationResult(finalTokens, slidingFixes, mergeFixes)
    }

    /**
     * Advances a [BeamState] through [emitted] words using compound-aware Bigram + Trigram scoring
     * and inserts the resulting state into `beam[srcEnd]`.
     */
    private fun advanceAndInsert(
        beam: Array<HashMap<BeamKey, BeamState>>,
        from: BeamState,
        srcStart: Int,
        srcEnd: Int,
        emitted: List<String>,
        isUnlinkedTier1Merge: Boolean,
        preservesBaseline: Boolean
    ) {
        var prev2 = from.prev2
        var prev1 = from.prev1
        var prevBonded = from.prevBonded
        var pendingMerge = from.pendingMergeBonus
        var score = from.score

        for (i in emitted.indices) {
            val cur = emitted[i]
            val rawScore = effectiveSyllableScore(cur)
            score += if (rawScore <= OfflineVietnameseDict.SCORE_INVALID_GHOST &&
                !preservesBaseline &&
                VietnameseSyllableValidator.isValidSyllable(cur)
            ) {
                OfflineVietnameseDict.SCORE_RARE_VALID
            } else {
                rawScore
            }

            val hasBigram = prev1.isNotEmpty() && dict.getBigramBonusNormalized(prev1, cur) > 0
            val hasTrigram = prev2.isNotEmpty() && prev1.isNotEmpty() &&
                dict.getTrigramBonusNormalized(prev2, prev1, cur) > 0

            if (hasBigram) {
                score += if (!prevBonded || hasTrigram) {
                    OfflineVietnameseDict.BIGRAM_BONUS
                } else {
                    OVERLAP_BIGRAM_BONUS
                }
                // Complete pending right-context merge coherence bonus for previous merged word
                if (pendingMerge) {
                    score += MERGE_COHERENCE_BONUS
                    pendingMerge = false
                }
            } else {
                pendingMerge = false
            }

            if (hasTrigram) {
                score += OfflineVietnameseDict.TRIGRAM_BONUS
            }

            // If this step itself is a 2->1 merge of two unlinked Tier-1 syllables:
            // award coherence bonus immediately if bonded on the left, otherwise defer to next word.
            if (isUnlinkedTier1Merge && i == 0) {
                if (hasBigram) {
                    score += MERGE_COHERENCE_BONUS
                    pendingMerge = false
                } else {
                    pendingMerge = true
                }
            }

            prev2 = prev1
            prev1 = cur
            prevBonded = hasBigram
        }

        val targetMap = beam[srcEnd]
        val key = BeamKey(prev1, prevBonded, pendingMerge)
        val existing = targetMap[key]
        if (existing == null || score > existing.score) {
            targetMap[key] = BeamState(
                prev2 = prev2,
                prev1 = prev1,
                prevBonded = prevBonded,
                pendingMergeBonus = pendingMerge,
                score = score,
                backPtr = from,
                srcStart = srcStart,
                srcEnd = srcEnd,
                emitted = emitted,
                isBaselinePath = preservesBaseline
            )
        } else if (preservesBaseline && !existing.isBaselinePath) {
            // Never let the pure-original baseline be completely lost if it ties
            if (score == existing.score) {
                targetMap[key] = BeamState(
                    prev2 = prev2,
                    prev1 = prev1,
                    prevBonded = prevBonded,
                    pendingMergeBonus = pendingMerge,
                    score = score,
                    backPtr = from,
                    srcStart = srcStart,
                    srcEnd = srcEnd,
                    emitted = emitted,
                    isBaselinePath = true
                )
            }
        }
    }

    private fun selectTopBeamStates(map: HashMap<BeamKey, BeamState>): List<BeamState> {
        if (map.size <= BEAM_WIDTH) return map.values.toList()
        val sorted = map.values.sortedByDescending { it.score }
        val top = ArrayList<BeamState>(BEAM_WIDTH + 1)
        var hasBaseline = false
        for (i in 0 until BEAM_WIDTH) {
            val st = sorted[i]
            if (st.isBaselinePath) hasBaseline = true
            top.add(st)
        }
        if (!hasBaseline) {
            sorted.firstOrNull { it.isBaselinePath }?.let { top.add(it) }
        }
        return top
    }

    private fun reconstructSteps(finalState: BeamState, words: Array<String>): List<ClauseStep> {
        val reversed = ArrayList<ClauseStep>()
        var cur: BeamState? = finalState
        while (cur != null && cur.backPtr != null) {
            val srcLen = cur.srcEnd - cur.srcStart
            val changed = srcLen != cur.emitted.size ||
                (0 until srcLen).any { k -> words[cur.srcStart + k] != cur.emitted[k] }
            reversed.add(
                ClauseStep(
                    srcStart = cur.srcStart,
                    srcEnd = cur.srcEnd,
                    emitted = cur.emitted,
                    changed = changed
                )
            )
            cur = cur.backPtr
        }
        reversed.reverse()
        return reversed
    }

    /**
     * Evaluates a contiguous changed group `[groupStartIdx until groupEndIdx]` inside the full
     * clause (with up to 2 words of left & right context) using the exact same compound-aware
     * scoring model, and verifies `candidateScore - originalScore >= MIN_SCORE_GAIN`.
     */
    private fun verifyChangedGroupGain(
        steps: List<ClauseStep>,
        groupStartIdx: Int,
        groupEndIdx: Int,
        words: Array<String>
    ): Boolean {
        val leftWords = ArrayList<String>(2)
        if (groupStartIdx > 0) {
            val prevEmitted = steps[groupStartIdx - 1].emitted
            if (groupStartIdx > 1 && prevEmitted.size == 1) {
                steps[groupStartIdx - 2].emitted.lastOrNull()?.let { leftWords.add(it) }
            }
            if (prevEmitted.size >= 2) {
                leftWords.add(prevEmitted[prevEmitted.lastIndex - 1])
            }
            prevEmitted.lastOrNull()?.let { leftWords.add(it) }
        }

        val rightWords = ArrayList<String>(2)
        var rIdx = groupEndIdx
        while (rIdx < steps.size && rightWords.size < 2) {
            for (w in steps[rIdx].emitted) {
                rightWords.add(w)
                if (rightWords.size >= 2) break
            }
            rIdx++
        }

        val srcStart = steps[groupStartIdx].srcStart
        val srcEnd = steps[groupEndIdx - 1].srcEnd

        val origSeq = ArrayList<String>(leftWords.size + (srcEnd - srcStart) + rightWords.size)
        origSeq.addAll(leftWords)
        for (k in srcStart until srcEnd) origSeq.add(words[k])
        origSeq.addAll(rightWords)

        val candSeq = ArrayList<String>(leftWords.size + (srcEnd - srcStart) + rightWords.size)
        val candMergeFlags = ArrayList<Boolean>(leftWords.size + (srcEnd - srcStart) + rightWords.size)
        for (w in leftWords) {
            candSeq.add(w)
            candMergeFlags.add(false)
        }
        for (k in groupStartIdx until groupEndIdx) {
            val st = steps[k]
            val isUnlinkedTier1Merge = (st.srcEnd - st.srcStart == 2 && st.emitted.size == 1) &&
                dict.getSyllableScoreNormalized(words[st.srcStart]) >= OfflineVietnameseDict.SCORE_COMMON &&
                dict.getSyllableScoreNormalized(words[st.srcStart + 1]) >= OfflineVietnameseDict.SCORE_COMMON &&
                dict.getBigramBonusNormalized(words[st.srcStart], words[st.srcStart + 1]) == 0 &&
                dict.getSyllableScoreNormalized(st.emitted[0]) >= OfflineVietnameseDict.SCORE_COMMON
            for (i in st.emitted.indices) {
                candSeq.add(st.emitted[i])
                candMergeFlags.add(isUnlinkedTier1Merge && i == 0)
            }
        }
        for (w in rightWords) {
            candSeq.add(w)
            candMergeFlags.add(false)
        }

        val origScore = scoreSequence(origSeq, null)
        val candScore = scoreSequence(candSeq, candMergeFlags)
        return (candScore - origScore) >= MIN_SCORE_GAIN
    }

    private fun scoreSequence(seq: List<String>, unlinkedMergeFlags: List<Boolean>?): Int {
        var prev2 = ""
        var prev1 = ""
        var prevBonded = false
        var pendingMerge = false
        var score = 0

        for (i in seq.indices) {
            val cur = seq[i]
            val rawScore = effectiveSyllableScore(cur)
            score += if (rawScore <= OfflineVietnameseDict.SCORE_INVALID_GHOST &&
                unlinkedMergeFlags != null &&
                VietnameseSyllableValidator.isValidSyllable(cur)
            ) {
                OfflineVietnameseDict.SCORE_RARE_VALID
            } else {
                rawScore
            }

            val hasBigram = prev1.isNotEmpty() && dict.getBigramBonusNormalized(prev1, cur) > 0
            val hasTrigram = prev2.isNotEmpty() && prev1.isNotEmpty() &&
                dict.getTrigramBonusNormalized(prev2, prev1, cur) > 0

            if (hasBigram) {
                score += if (!prevBonded || hasTrigram) {
                    OfflineVietnameseDict.BIGRAM_BONUS
                } else {
                    OVERLAP_BIGRAM_BONUS
                }
                if (pendingMerge) {
                    score += MERGE_COHERENCE_BONUS
                    pendingMerge = false
                }
            } else {
                pendingMerge = false
            }

            if (hasTrigram) {
                score += OfflineVietnameseDict.TRIGRAM_BONUS
            }

            if (unlinkedMergeFlags != null && unlinkedMergeFlags[i]) {
                if (hasBigram) {
                    score += MERGE_COHERENCE_BONUS
                    pendingMerge = false
                } else {
                    pendingMerge = true
                }
            }

            prev2 = prev1
            prev1 = cur
            prevBonded = hasBigram
        }
        return score
    }

    /**
     * Character-level Viterbi DP over indices `0..n` partitioning [raw] into `minSegs..maxSegs`
     * real Vietnamese syllables (`score > SCORE_INVALID_GHOST`), returning up to [MAX_CHAR_CANDIDATES]
     * top segmentations so the outer clause DP can pick the best fit in sentence context.
     */
    private fun viterbiCharacterSplits(
        raw: String,
        minSegs: Int,
        maxSegs: Int
    ): List<CharSplitCandidate> {
        val n = raw.length
        if (n == 0) return emptyList()

        val dp = Array(n + 1) { Array<HashMap<String, CharSplitCandidate>?>(maxSegs + 1) { null } }
        dp[0][0] = HashMap<String, CharSplitCandidate>(2).apply {
            put("", CharSplitCandidate(emptyList(), 0))
        }

        for (i in 0 until n) {
            for (segCount in 0 until maxSegs) {
                val states = dp[i][segCount] ?: continue
                val nextSegCount = segCount + 1
                val maxEnd = minOf(n, i + MAX_SYLLABLE_LEN)

                for (j in (i + 1)..maxEnd) {
                    val remainingChars = n - j
                    val remainingSegs = maxSegs - nextSegCount
                    if (remainingChars > remainingSegs * MAX_SYLLABLE_LEN) continue
                    if (remainingChars > 0 && remainingSegs == 0) continue

                    val rawSeg = raw.substring(i, j)
                    val seg = VietnameseSyllableValidator.normalizeTonePlacement(rawSeg)
                    val unigramScore = dict.getSyllableScoreNormalized(seg)
                    if (unigramScore <= OfflineVietnameseDict.SCORE_INVALID_GHOST) continue

                    for ((prevSeg, prevCand) in states) {
                        var candScore = prevCand.internalScore + unigramScore
                        if (segCount > 0) {
                            candScore += dict.getBigramBonusNormalized(prevSeg, seg)
                        }
                        var targetMap = dp[j][nextSegCount]
                        if (targetMap == null) {
                            targetMap = HashMap(4)
                            dp[j][nextSegCount] = targetMap
                        }
                        val existing = targetMap[seg]
                        if (existing == null || candScore > existing.internalScore) {
                            targetMap[seg] = CharSplitCandidate(
                                segments = prevCand.segments + seg,
                                internalScore = candScore
                            )
                        }
                    }
                }
            }
        }

        val results = ArrayList<CharSplitCandidate>(8)
        for (segCount in minSegs..maxSegs) {
            val finalStates = dp[n][segCount] ?: continue
            results.addAll(finalStates.values)
        }
        if (results.size <= MAX_CHAR_CANDIDATES) return results
        results.sortByDescending { it.internalScore }
        return results.subList(0, MAX_CHAR_CANDIDATES)
    }

    /**
     * Checks in O(1) whether `raw` has ANY valid first-syllable prefix of length != [originalFirstLen].
     */
    private fun hasAlternativeFirstCut(raw: String, originalFirstLen: Int): Boolean {
        val maxCut = minOf(raw.length, MAX_SYLLABLE_LEN)
        for (cut in 1..maxCut) {
            if (cut == originalFirstLen) continue
            if (dict.isRealSyllableNormalized(raw.substring(0, cut))) {
                return true
            }
        }
        return false
    }

    private fun buildReplacementTokens(
        originalSlice: List<WordToken>,
        segments: List<String>
    ): List<WordToken> {
        val firstOrig = originalSlice.first()
        val lastOrig = originalSlice.last()
        val allCaps = originalSlice.all { isAllCaps(it.core) }
        val firstCapitalized = firstOrig.core.firstOrNull()?.isUpperCase() == true

        return segments.mapIndexed { idx, seg ->
            val cased = when {
                allCaps -> seg.uppercase()
                idx == 0 && firstCapitalized -> seg.replaceFirstChar { it.uppercaseChar() }
                else -> seg
            }
            WordToken(
                leadingPunct = if (idx == 0) firstOrig.leadingPunct else "",
                core = cased,
                trailingPunct = if (idx == segments.lastIndex) lastOrig.trailingPunct else ""
            )
        }
    }

    private fun isAllCaps(core: String): Boolean {
        var hasLetter = false
        for (ch in core) {
            if (ch.isLetter()) {
                hasLetter = true
                if (!ch.isUpperCase()) return false
            }
        }
        return hasLetter
    }

    /**
     * Returns `true` when [index] starts a new sentence or quoted clause.
     */
    private fun isSentenceStartToken(tokens: List<WordToken>, index: Int): Boolean {
        if (index == 0) return true
        val cur = tokens[index]
        if (cur.leadingPunct.any { it in "\"“‘([«-–—" }) return true
        val prevPunct = tokens[index - 1].trailingPunct
        if (prevPunct.any { it in ".!?:…;—–\n" }) return true
        return false
    }

    /**
     * Protects pure-ASCII ALL-CAPS acronyms (e.g., `AI`, `API`, `NASA`, `HTML`, `PDF`, `EPUB`,
     * `CPU`, `RAM`, `VIP`, `CEO`, `TP`, `HCM`, `OCR`, `TTS`, `URL`) while still repairing ALL-CAPS
     * Vietnamese headings that contain diacritics (e.g., `NG ƯỜI Đ ỌC`, `PH ẦN GI ỚI THI ỆU`).
     */
    private fun isProtectedAcronym(tokens: List<WordToken>, index: Int): Boolean {
        val core = tokens[index].core
        if (core.length !in 2..8) return false
        for (ch in core) {
            if (ch !in 'A'..'Z') return false
        }
        // If directly adjacent (no punctuation) to an ALL-CAPS Vietnamese token with diacritics
        // (e.g., "NG ƯỜI", "PH ẦN", "CH ƯƠNG"), allow Vietnamese ALL-CAPS heading repair.
        val prev = tokens.getOrNull(index - 1)
        val next = tokens.getOrNull(index + 1)
        val mergesWithNextHeading = next != null &&
            tokens[index].trailingPunct.isEmpty() &&
            next.leadingPunct.isEmpty() &&
            isAllCaps(next.core) &&
            next.core.any { it.code > 127 } &&
            VietnameseSyllableValidator.isValidSyllable(tokens[index].lowerCore + next.lowerCore)
        val mergesWithPrevHeading = prev != null &&
            prev.trailingPunct.isEmpty() &&
            tokens[index].leadingPunct.isEmpty() &&
            isAllCaps(prev.core) &&
            prev.core.any { it.code > 127 } &&
            VietnameseSyllableValidator.isValidSyllable(prev.lowerCore + tokens[index].lowerCore)
        if (mergesWithNextHeading || mergesWithPrevHeading) return false
        return true
    }

    /**
     * Protects sentence-start capitalized pure-ASCII foreign proper nouns (e.g., `Kira`, `Naruto`,
     * `Sasuke`, `Tokyo`, `London`) that are not valid Vietnamese syllables and not bare-consonant
     * splits (`Ng ười`, `Th ường`) from being split into unrelated Vietnamese syllables (`Ki ra`).
     */
    private fun isProtectedSentenceStartForeignName(tokens: List<WordToken>, index: Int): Boolean {
        val tok = tokens[index]
        val core = tok.core
        if (core.length < 3 || !core[0].isUpperCase() || isAllCaps(core)) return false
        if (!isSentenceStartToken(tokens, index)) return false
        // Must be pure ASCII (real Vietnamese fused sentence-starts like "Đượcrồi", "Cómột", "Ýtới" carry diacritics)
        if (!core.all { it.code < 128 }) return false
        // Never block bare-consonant onset splits (e.g., "Ng ười", "Th ường")
        if (VietnameseSyllableValidator.hasNoVowel(tok.lowerCore)) return false
        // Only protect when it is NOT a valid Vietnamese syllable itself (e.g., "Kira", "Naruto", "Sasuke")
        if (effectiveSyllableScore(tok.lowerCore) > OfflineVietnameseDict.SCORE_INVALID_GHOST) return false
        // Exception: if it can merge with the next lowercase fragment into a real Vietnamese syllable (e.g., "Xu yên")
        val next = tokens.getOrNull(index + 1)
        if (next != null && tok.trailingPunct.isEmpty() && next.leadingPunct.isEmpty() && next.core.firstOrNull()?.isLowerCase() == true) {
            val merged = VietnameseSyllableValidator.normalizeTonePlacement(tok.lowerCore + next.lowerCore)
            if (VietnameseSyllableValidator.isValidSyllable(merged) && dict.isRealSyllableNormalized(merged)) {
                return false
            }
        }
        return true
    }

    /**
     * Protects mid-sentence capitalized proper nouns (e.g., `Lý Tiêu`, `Hà Nội`, `Kira`, `Alice`,
     * `Naruto`, `Sasuke`) from ever being split or merged, while still repairing broken capitalized
     * bare-consonant onsets (e.g., `Ng ười`, `Đ ược`).
     */
    private fun isMidSentenceProperNoun(tokens: List<WordToken>, index: Int): Boolean {
        val tok = tokens[index]
        val core = tok.core
        if (core.isEmpty() || !core[0].isUpperCase()) return false
        if (isAllCaps(core)) return false
        if (isSentenceStartToken(tokens, index)) return false

        // Exception: bare vowelless consonant onset immediately before a lowercase tail that joins into
        // a valid Vietnamese syllable (e.g., "Ng ười", "Đ ược").
        if (VietnameseSyllableValidator.hasNoVowel(tok.lowerCore)) {
            val next = tokens.getOrNull(index + 1)
            if (next != null &&
                tok.trailingPunct.isEmpty() &&
                next.leadingPunct.isEmpty() &&
                next.core.firstOrNull()?.isLowerCase() == true
            ) {
                val merged = VietnameseSyllableValidator.normalizeTonePlacement(tok.lowerCore + next.lowerCore)
                if (VietnameseSyllableValidator.isValidSyllable(merged) &&
                    dict.isRealSyllableNormalized(merged)
                ) {
                    return false
                }
            }
        }
        return true
    }

    private fun isEligibleVietnameseCore(
        core: String,
        lowerCore: String,
        protectedWords: Set<String>
    ): Boolean {
        if (core.isEmpty()) return false
        if (!isPureVietnameseLetters(core)) return false
        if (lowerCore in protectedWords && dict.isRealSyllableNormalized(lowerCore)) return false
        if (isProtectedEnglishWord(lowerCore)) return false
        return true
    }

    /**
     * Guardrail: protects common pure-ASCII English words (via `EnglishDictionary` when loaded,
     * plus a curated fallback common English lexicon) from being split or merged as Vietnamese.
     * Never blocks genuine common Vietnamese syllables (e.g., "ba", "ma", "la", "an", "ban", "con", "do").
     */
    private fun isProtectedEnglishWord(lowerCore: String): Boolean {
        if (lowerCore.length < 3) return false
        for (ch in lowerCore) {
            if (ch !in 'a'..'z') return false
        }
        // If it is already a real Vietnamese Tier-1 common syllable (e.g., "ban", "can", "con", "man", "tan"),
        // treat it as Vietnamese rather than English.
        if (VietnameseSyllableValidator.isValidSyllable(lowerCore) &&
            dict.getSyllableScoreNormalized(lowerCore) >= OfflineVietnameseDict.SCORE_COMMON
        ) {
            return false
        }
        if (EnglishDictionary.isLoaded && EnglishDictionary.isKnownWord(lowerCore)) {
            return true
        }
        return lowerCore in COMMON_ENGLISH_FALLBACK_WORDS
    }

    /**
     * Zero-regex check: verifies every char is a Vietnamese alphabet letter
     * (excludes digits and non-Vietnamese Latin letters f, j, w, z).
     */
    private fun isPureVietnameseLetters(word: String): Boolean {
        if (word.isEmpty()) return false
        for (i in word.indices) {
            val ch = word[i]
            if (!ch.isLetter()) return false
            when (ch.lowercaseChar()) {
                'f', 'j', 'w', 'z' -> return false
            }
            // Reject non-Latin scripts (CJK, Cyrillic, etc.)
            if (ch.code > 0x1EF9) return false
        }
        return true
    }

    private fun buildProtectedWordSet(properNouns: Collection<String>): Set<String> {
        if (properNouns.isEmpty()) return emptySet()
        val set = HashSet<String>(properNouns.size * 2)
        for (noun in properNouns) {
            val parts = noun.trim().split(' ')
            for (part in parts) {
                val p = part.trim()
                if (p.length >= 2) {
                    set.add(p.lowercase())
                }
            }
        }
        return set
    }

    private fun tokenize(text: String): List<WordToken> {
        val result = ArrayList<WordToken>(text.length / 5 + 4)
        var i = 0
        val n = text.length
        while (i < n) {
            while (i < n && text[i] == ' ') i++
            if (i >= n) break
            var j = i
            while (j < n && text[j] != ' ') j++

            val raw = text.substring(i, j)
            var start = 0
            var end = raw.length
            while (start < end && !raw[start].isLetterOrDigit()) start++
            while (end > start && !raw[end - 1].isLetterOrDigit()) end--

            result.add(
                WordToken(
                    leadingPunct = raw.substring(0, start),
                    core = raw.substring(start, end),
                    trailingPunct = raw.substring(end)
                )
            )
            i = j
        }
        return result
    }
}
