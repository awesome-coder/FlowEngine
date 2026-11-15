/**
 * Adds lightweight text statistics to a message.
 * Demonstrates a second JavaScript plugin and structured output.
 */
module.exports = {
  type: "word-count",
  name: "Word Count",
  category: "Custom",
  color: "#7C3AED",
  icon: "text-search",
  description: "Count words and characters in a string and attach a stats object.",
  inputs: 1,
  outputs: 1,
  outputLabels: ["out"],
  keywords: ["text", "count", "words"],
  defaults: {
    property: "payload",
    lowercase: false
  },

  execute: function (msg, config, node) {
    var text = String(msg[config.property || "payload"] || "");
    var normalized = config.lowercase ? text.toLowerCase() : text;
    var words = normalized.trim() ? normalized.trim().split(/\s+/) : [];
    msg.stats = {
      words: words.length,
      characters: normalized.length,
      uniqueWords: words.filter(function (word, index) {
        return words.indexOf(word) === index;
      }).length
    };
    node.status({ fill: "green", shape: "dot", text: words.length + " words" });
    return msg;
  }
};
