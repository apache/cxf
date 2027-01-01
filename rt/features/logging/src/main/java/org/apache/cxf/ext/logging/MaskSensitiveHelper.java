/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.cxf.ext.logging;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.cxf.message.Message;

public class MaskSensitiveHelper {
    private static final String ATTR_NAME_TEMPLATE = "-ATTR_NAME-";
    private static final String ELEMENT_NAME_TEMPLATE = "-ELEMENT_NAME-";
    // see https://www.w3.org/TR/REC-xml-names/#NT-NCName for allowed chars in namespace prefix
    private static final String PATTERN_XML_NAMESPACE_PREFIX = "[\\w.\\-\\u00B7\\u00C0-\\u00D6\\u00D8-\\u00F6"
            + "\\u00F8-\\u02FF\\u0300-\\u037D\\u037F-\\u1FFF\\u200C-\\u200D\\u203F-\\u2040\\u2070-\\u218F"
            + "\\u2C00-\\u2FEF\\u3001-\\uD7FF\\uF900-\\uFDCF\\uFDF0-\\uFFFD]+";
    private static final String MATCH_PATTERN_XML_TEMPLATE =
        "(<(" + PATTERN_XML_NAMESPACE_PREFIX + ":)?-ELEMENT_NAME-\\b(?:(?!/>)" 
            + "[^>])*?>)(.*?)(</(" + PATTERN_XML_NAMESPACE_PREFIX + ":)?-ELEMENT_NAME->)";
    private static final String REPLACEMENT_XML_TEMPLATE = "$1XXX$4";
    private static final String MATCH_PATTERN_JSON_TEMPLATE_ARRAY 
        = "\"-ELEMENT_NAME-\"[ \\t]*:[ \\t]*[\\[]((\\s*\".\"),?)+[\\]]";
    private static final String REPLACEMENT_JSON_TEMPLATE_ARRAY 
        = "\"-ELEMENT_NAME-\": [\"X\",\"X\",\"X\"]";
    private static final String MATCH_PATTERN_JSON_TEMPLATE = "\"-ELEMENT_NAME-\"[ \\t]*:[ \\t]*\"(.*?)\"";
    private static final String REPLACEMENT_JSON_TEMPLATE = "\"-ELEMENT_NAME-\": \"XXX\"";
    private static final String MASKED_HEADER_VALUE = "XXX";
    
    // Case-sensitive attribute pattern; supports optional namespace prefix; preserves original quotes
    // Groups: 1=full attr name (w/ optional prefix), 2=open quote, 3=value, 4=close quote (backref to 2)
    private static final String MATCH_PATTERN_XML_ATTR_TEMPLATE =
            "(\\b(?:" + PATTERN_XML_NAMESPACE_PREFIX + ":)?" + ATTR_NAME_TEMPLATE + ")\\s*=\\s*(\"|')(.*?)(\\2)";
    private static final String REPLACEMENT_XML_ATTR_TEMPLATE = "$1=$2XXX$4";

    // For a message that was cut. Groups: 1=start of a comment, CDATA or instruction, 2=tag name, with the slash of an
    // end tag, 3=slash before the '>' of an empty element, 4=open quote of an attribute value
    private static final Pattern XML_TOKEN =
        Pattern.compile("(<!--|<!\\[CDATA\\[|<\\?)|<(/?[^\\s<>/!?]+)|(/?)>|=\\s*([\"'])");

    private static final String XML_CONTENT = "xml";
    private static final String HTML_CONTENT = "html";
    private static final String JSON_CONTENT = "json";

    private static class ReplacementPair {
        private final Pattern matchPattern;
        private final String replacement;

        ReplacementPair(String matchPattern, String replacement) {
            this.matchPattern = Pattern.compile(matchPattern, Pattern.DOTALL);
            this.replacement = replacement;
        }
    }

    private final Set<ReplacementPair> replacementsXMLElements = new HashSet<>();
    private final Set<ReplacementPair> replacementsJSON = new HashSet<>();
    private final Set<ReplacementPair> replacementsXMLAttributes = new HashSet<>();
    private final Set<Pattern> sensitiveXMLElementNames = new HashSet<>();
    private final Set<Pattern> sensitiveXMLAttributeNames = new HashSet<>();

    public void setSensitiveElementNames(final Set<String> sensitiveElementNames) {
        replacementsXMLElements.clear();
        replacementsJSON.clear();
        sensitiveXMLElementNames.clear();
        addSensitiveElementNames(sensitiveElementNames);
    }

    public void addSensitiveElementNames(final Set<String> sensitiveElementNames) {
        for (final String sensitiveName : sensitiveElementNames) {
            sensitiveXMLElementNames.add(
                Pattern.compile("\\A(?:" + PATTERN_XML_NAMESPACE_PREFIX + ":)?(?:" + sensitiveName + ")\\z"));
            addReplacementPair(MATCH_PATTERN_XML_TEMPLATE, REPLACEMENT_XML_TEMPLATE,
                sensitiveName, replacementsXMLElements);
            addReplacementPair(MATCH_PATTERN_JSON_TEMPLATE_ARRAY, REPLACEMENT_JSON_TEMPLATE_ARRAY,
                sensitiveName, replacementsJSON);
            addReplacementPair(MATCH_PATTERN_JSON_TEMPLATE, REPLACEMENT_JSON_TEMPLATE,
                sensitiveName, replacementsJSON);
        }
    }
    
    /** Adds attribute names to be masked in XML/HTML logs (values replaced with "XXX"). */
    public void addSensitiveAttributeNames(final Set<String> sensitiveAttributeNames) {
        if (sensitiveAttributeNames == null || sensitiveAttributeNames.isEmpty()) {
            return;
        }
        for (final String attr : sensitiveAttributeNames) {
            final String match = MATCH_PATTERN_XML_ATTR_TEMPLATE.replace(ATTR_NAME_TEMPLATE, Pattern.quote(attr));
            final String repl  = REPLACEMENT_XML_ATTR_TEMPLATE.replace(ATTR_NAME_TEMPLATE, escapeForReplacement(attr));
            replacementsXMLAttributes.add(new ReplacementPair(match, repl));
            sensitiveXMLAttributeNames.add(Pattern.compile("\\b" + Pattern.quote(attr) + "\\s*\\z"));
        }
    }

    /** Optional convenience resetter if you want it. */
    public void setSensitiveAttributeNames(final Set<String> sensitiveAttributeNames) {
        replacementsXMLAttributes.clear();
        sensitiveXMLAttributeNames.clear();
        addSensitiveAttributeNames(sensitiveAttributeNames);
    }

    private void addReplacementPair(final String matchPatternTemplate,
                                    final String replacementTemplate,
                                    final String sensitiveName,
                                    final Set<ReplacementPair> replacements) {
        final String matchPatternXML = matchPatternTemplate.replaceAll(ELEMENT_NAME_TEMPLATE, sensitiveName);
        final String replacementXML = replacementTemplate.replaceAll(ELEMENT_NAME_TEMPLATE, sensitiveName);
        replacements.add(new ReplacementPair(matchPatternXML, replacementXML));
    }

    public String maskSensitiveElements(
            final Message message,
            final String originalLogString) {
        if (replacementsXMLElements.isEmpty() && replacementsJSON.isEmpty()
            && replacementsXMLAttributes.isEmpty()
                || originalLogString == null || message == null) {
            return originalLogString;
        }
        final String contentType = (String) message.get(Message.CONTENT_TYPE);
        if (contentType == null) {
            return originalLogString;
        }
        final String lowerCaseContentType = contentType.toLowerCase();
        if (isXmlOrHtml(lowerCaseContentType)) {
            String replacedElement = applyMasks(originalLogString, replacementsXMLElements);
            return replacedElement == null ? replacedElement 
                : applyMasks(replacedElement, replacementsXMLAttributes);
        } else if (lowerCaseContentType.contains(JSON_CONTENT)) {
            return applyMasks(originalLogString, replacementsJSON);
        }
        return originalLogString;
    }

    /**
     * Masks the XML/HTML value that was cut because the message is longer than the limit of the log: a sensitive
     * element without its end tag, or a sensitive attribute without its closing quote, is masked up to the end.
     * To be called before {@link #maskSensitiveElements(Message, String)}, and only if the message was truncated.
     */
    public String maskTruncatedValue(final Message message, final String xml) {
        final String contentType = (String) message.get(Message.CONTENT_TYPE);
        if (sensitiveXMLElementNames.isEmpty() && sensitiveXMLAttributeNames.isEmpty()
            || contentType == null || !isXmlOrHtml(contentType.toLowerCase())) {
            return xml;
        }
        final StringBuilder masked = new StringBuilder();
        int copied = 0; // everything before this index is already in "masked"
        String tag = null; // the current tag
        String openName = null; // the outermost sensitive element that is open
        int openIndex = 0; // the end of its start tag in "masked"
        int depth = 0;
        final Matcher token = XML_TOKEN.matcher(xml);
        int next = 0;
        while (next != -1 && token.find(next)) {
            final int previous = next;
            next = token.end();
            if (token.group(1) != null) {
                if (openName != null) { // an end tag in here does not close the element
                    final String start = token.group(1);
                    next = xml.indexOf("<!--".equals(start) ? "-->" : "<?".equals(start) ? "?>" : "]]>", next);
                }
            } else if (token.group(2) != null) {
                tag = token.group(2);
            } else if (token.group(4) != null) {
                final int end = xml.indexOf(token.group(4), next);
                final String value = xml.substring(next, end == -1 ? xml.length() : end);
                if (end != -1 && value.indexOf('<') != -1) {
                    continue; // a quote in the text
                }
                if (matchesAny(sensitiveXMLAttributeNames, xml.substring(previous, token.start()))) {
                    masked.append(xml, copied, next).append("XXX");
                    copied = next + value.length();
                    next = end;
                } else if (end != -1) {
                    next = end;
                }
            } else if (tag != null) {
                if (token.group(3).isEmpty()) {
                    if (openName == null && matchesAny(sensitiveXMLElementNames, tag)) {
                        openName = tag;
                        openIndex = masked.length() + next - copied;
                        depth = 1;
                    } else if (tag.equals(openName)) {
                        depth++;
                    } else if (tag.equals("/" + openName) && --depth == 0) {
                        openName = null;
                    }
                }
                tag = null;
            }
        }
        masked.append(xml, copied, xml.length());
        if (openName != null) {
            masked.setLength(openIndex);
            masked.append("XXX");
        }
        return masked.toString();
    }

    private static boolean matchesAny(final Set<Pattern> patterns, final String text) {
        for (final Pattern pattern : patterns) {
            if (pattern.matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isXmlOrHtml(final String lowerCaseContentType) {
        return lowerCaseContentType.contains(XML_CONTENT) || lowerCaseContentType.contains(HTML_CONTENT);
    }

    public void maskHeaders(
            final Map<String, String> headerMap,
            final Set<String> sensitiveHeaderNames) {
        Set<String> sensitiveNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String sensitiveName : sensitiveHeaderNames) {
            if (sensitiveName != null) {
                sensitiveNames.add(sensitiveName);
            }
        }
        headerMap.replaceAll((name, value) -> name != null && value != null && sensitiveNames.contains(name)
            ? MASKED_HEADER_VALUE : value);
    }

    private String applyMasks(String originalLogString, Set<ReplacementPair> replacementPairs) {
        String resultString = originalLogString;
        for (final ReplacementPair replacementPair : replacementPairs) {
            resultString = replacementPair.matchPattern.matcher(resultString).replaceAll(replacementPair.replacement);
        }
        return resultString;
    }
    
    private static String escapeForReplacement(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return s.replace("\\", "\\\\").replace("$", "\\$");
    }
}
