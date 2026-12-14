import { ArrowDownUp, Box, Braces, Bug, Calculator, CaseUpper, Clock3, CloudUpload, Code2, FileCode2, GitBranch, Globe2, MessageSquareText, Puzzle, RadioTower, Reply, Send, SlidersHorizontal, Sparkles, StickyNote, TextSearch, TriangleAlert, Type, Webhook, Zap } from 'lucide-react';
const ICONS = {
    zap: Zap,
    globe: Globe2,
    globe2: Globe2,
    webhook: Webhook,
    code: Code2,
    code2: Code2,
    'sliders-horizontal': SlidersHorizontal,
    'git-branch': GitBranch,
    'clock3': Clock3,
    clock: Clock3,
    'file-code2': FileCode2,
    'file-code': FileCode2,
    braces: Braces,
    bug: Bug,
    send: Send,
    reply: Reply,
    'sticky-note': StickyNote,
    'message-square': MessageSquareText,
    'case-upper': CaseUpper,
    'text-search': TextSearch,
    puzzle: Puzzle,
    sparkles: Sparkles,
    'arrow-down-up': ArrowDownUp,
    type: Type,
    'alert-triangle': TriangleAlert,
    'radio-tower': RadioTower,
    'cloud-upload': CloudUpload,
    calculator: Calculator,
};
export function iconFor(name) {
    if (!name)
        return Box;
    return ICONS[name] ?? Box;
}
