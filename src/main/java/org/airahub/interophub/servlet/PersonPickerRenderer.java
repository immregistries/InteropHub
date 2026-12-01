package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.airahub.interophub.service.PersonPicker;
import org.airahub.interophub.service.PersonPickerService;

/**
 * Writes the markup for the universal person picker
 * (docs/tasks/universal-person-picker.md, Section 6). {@code js/person-picker.js}
 * drives it; the page includes {@link #scriptTag(String)}. Disabled matches
 * use the shared {@code aira-search-option[aria-disabled]} style (aira-web
 * 0.1.18). The picker writes hidden
 * {@code person.N.*} fields into the surrounding form, which the screen's
 * POST handler reads with {@link PersonPicker#parse}.
 */
public final class PersonPickerRenderer {

    /**
     * @param contextKey the {@code PersonPickerContext} key
     * @param targetId   the topic, space, ... people are added to
     * @param idPrefix   unique prefix for element ids on the page
     * @param multiple   true to collect several people before submitting
     * @param label      the field label, e.g. "People to add"
     * @param gate       the private-space gate for the target, or null
     */
    public record Config(String contextKey, Long targetId, String idPrefix, boolean multiple, String label,
            PersonPickerService.Gate gate) {
    }

    private PersonPickerRenderer() {
    }

    public static String scriptTag(String contextPath) {
        return "<script src=\"" + contextPath + "/js/person-picker.js\" defer></script>";
    }

    public static void render(PrintWriter out, String contextPath, Config config) {
        String p = config.idPrefix();
        String searchUrl = contextPath + "/people/picker?context="
                + URLEncoder.encode(config.contextKey(), StandardCharsets.UTF_8) + "&targetId=" + config.targetId();
        StringBuilder attrs = new StringBuilder();
        attrs.append(" data-person-picker data-search-url=\"").append(esc(searchUrl)).append('"');
        if (config.multiple()) {
            attrs.append(" data-multiple");
        }
        if (config.gate() != null) {
            String spaceName = config.gate().space().getSpaceName();
            attrs.append(" data-space-name=\"").append(esc(spaceName)).append('"');
            attrs.append(" data-new-access=\"").append(config.gate().actorMayGrant()
                    ? PersonPicker.SpaceAccess.CONFIRM.name() : PersonPicker.SpaceAccess.BLOCKED.name()).append('"');
        }

        out.println("              <div class=\"aira-stack aira-stack--compact\"" + attrs + ">");
        out.println("                <div class=\"aira-field aira-dialog-search\">");
        out.println("                  <label for=\"" + p + "Query\">" + esc(config.label()) + "</label>");
        out.println("                  <input class=\"aira-input\" id=\"" + p + "Query\" type=\"search\""
                + " role=\"combobox\" aria-autocomplete=\"list\" aria-expanded=\"false\""
                + " aria-controls=\"" + p + "Listbox\" autocomplete=\"off\""
                + " placeholder=\"Type a name, email, or organization\" data-picker-query />");
        out.println("                  <div class=\"aira-search-popover\" hidden data-picker-popover>"
                + "<div class=\"aira-search-listbox\" role=\"listbox\" id=\"" + p + "Listbox\" data-picker-list>"
                + "</div></div>");
        out.println("                </div>");
        out.println("                <p class=\"aira-meta\" aria-live=\"polite\" data-picker-status></p>");
        if (config.gate() != null) {
            out.println("                <p class=\"aira-meta\">This topic is in the private <strong>"
                    + esc(config.gate().space().getSpaceName()) + "</strong> topic space. "
                    + (config.gate().actorMayGrant()
                            ? "Adding someone who is not a member gives them access to the whole space."
                            : "Only people who are already members of the space can be added; ask a space admin"
                                    + " to add anyone else.")
                    + "</p>");
        }
        out.println("                <div class=\"aira-stack aira-stack--compact\" data-picker-chosen></div>");

        // Fallback: enter someone new. JS shows it on "Someone else..." and copies it into the chosen list.
        out.println("                <fieldset class=\"aira-stack aira-stack--compact\" hidden data-picker-new>");
        out.println("                  <legend>Someone else</legend>");
        out.println("                  <div class=\"aira-field-row\">");
        field(out, p + "NewEmail", "Email (required)", "email", "email", 254);
        field(out, p + "NewFirst", "First name", "text", "firstName", 100);
        field(out, p + "NewLast", "Last name", "text", "lastName", 100);
        field(out, p + "NewOrg", "Organization", "text", "organization", 200);
        out.println("                  </div>");
        out.println("                  <div class=\"aira-action-group\">");
        out.println("                    <button class=\"aira-button aira-button--secondary aira-button--small\""
                + " type=\"button\" data-picker-new-add>" + (config.multiple() ? "Add to list" : "Use this person")
                + "</button>");
        out.println("                    <button class=\"aira-button aira-button--ghost aira-button--small\""
                + " type=\"button\" data-picker-new-cancel>Cancel</button>");
        out.println("                  </div>");
        out.println("                </fieldset>");
        out.println("              </div>");
    }

    private static void field(PrintWriter out, String id, String label, String type, String key, int maxLength) {
        out.println("                    <div class=\"aira-field\">");
        out.println("                      <label for=\"" + id + "\">" + label + "</label>");
        out.println("                      <input class=\"aira-input\" id=\"" + id + "\" type=\"" + type
                + "\" maxlength=\"" + maxLength + "\" data-picker-new-field=\"" + key + "\" />");
        out.println("                    </div>");
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
