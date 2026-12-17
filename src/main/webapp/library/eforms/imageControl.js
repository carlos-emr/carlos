(function ($) {
    var imagePathTag = /\$(\{|%7B)oscar_image_path(\}|%7D)/;

    // Rich Text Letters carry signatures in image sources, outside the pad's hidden field.
    // Use a stable local URL so save can tell whether the image is still the original.
    function letterSignature(src) {
        return typeof savedSignatureUrl === "function" && src && src.indexOf("/imageRenderingServlet?") !== -1
            ? savedSignatureUrl(src, true) : null;
    }

    /**
     * Converts image paths with template style tag to URL format using 'cfg_isrc'
     */
    $.fn.convertImageNodes = function () {
        return this.each(function () {
            var that = $(this);
            var src = that.attr("src");
            var local = letterSignature(src);
            if (local) {
                that.attr("data-carlos-original-signature", src);
                that.attr("src", local);
                return;
            }
            if (src == undefined || src == "" || src.search(imagePathTag) == -1) {
                return;
            }
            that.attr("template", src);
            that.attr("src", src.replace(imagePathTag, cfg_isrc));
        });
    };

    $.fn.convertImagePaths = function (value) {
        // Keep the old deployment URL out of the live document while mapping the images.
        var owner = typeof value === "string" && value.indexOf("/imageRenderingServlet?") !== -1
            ? document.implementation.createHTMLDocument("") : document;
        var valNode = $("<div>", owner).append(value);
        valNode.find("img").convertImageNodes();
        return valNode.html();
    };

    /**
     * Restores template format image paths.
     */
    $.fn.restoreImagePaths = function (value) {
        var valNode = $("<div>", document.implementation.createHTMLDocument("")).append(value);
        valNode.find("img").each(function () {
            var that = $(this);
            var original = that.attr("data-carlos-original-signature");
            if (original) {
                var local = letterSignature(original);
                if (local && local === that.attr("src")) {
                    // Serialize only the local path and query of the validated reference.
                    // Keep the original OSCAR context, encoded identifier and parameter order.
                    var reference = new URL(original, window.location.href);
                    if (reference.origin === window.location.origin) {
                        // Encode the URI once, retaining existing percent escapes verbatim.
                        var encoded = encodeURI(reference.pathname + reference.search);
                        this.setAttribute("src", encoded.replace(/%25([0-9a-f]{2})/gi, "%$1"));
                    }
                }
                that.removeAttr("data-carlos-original-signature");
                return;
            }
            var template = that.attr("template");
            if (!(template === undefined || template == "")) {
                that.attr("src", template);
                that.removeAttr("template");
            }
        });
        return valNode.html();
    };
})(jQuery);
