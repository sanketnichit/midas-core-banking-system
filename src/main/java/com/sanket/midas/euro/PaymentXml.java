package com.sanket.midas.euro;

import com.sanket.midas.exception.InvalidMoneyAmountException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Strict local XML profile inspired by payment instruction fields, not an ISO message schema. */
public final class PaymentXml {
    private static final String NS = "urn:midas:lab:credit-transfer:1";
    private static final Set<String> FIELDS = Set.of("EndToEndId","DebtorIBAN","CreditorIBAN",
            "CreditorName","InstdAmt","AcknowledgeDiscrepancy");

    private static final javax.xml.validation.Schema SCHEMA = loadSchema();

    private PaymentXml() {}

    private static javax.xml.validation.Schema loadSchema() {
        var factory = javax.xml.validation.SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
        try (var stream = PaymentXml.class.getResourceAsStream("/schemas/midas-credit-transfer-v1.xsd")) {
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            if (stream == null) throw new IllegalStateException("Missing payment schema");
            return factory.newSchema(new javax.xml.transform.stream.StreamSource(stream));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load local payment schema", e);
        }
    }

    public static EuroPaymentController.Instruction parse(String input) {
        try {
            if (input == null || input.length() > 8192) throw new IllegalArgumentException();
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
                @Override public void error(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException { throw e; }
                @Override public void fatalError(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException { throw e; }
            });
            var document = builder.parse(new InputSource(new StringReader(input)));
            var validator = SCHEMA.newValidator();
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            validator.validate(new javax.xml.transform.dom.DOMSource(document));
            Element root = document.getDocumentElement();
            if (!NS.equals(root.getNamespaceURI()) || !"CreditTransfer".equals(root.getLocalName()))
                throw new IllegalArgumentException();
            Map<String,String> values = new HashMap<>();
            for (Node n=root.getFirstChild();n!=null;n=n.getNextSibling()) {
                if (n.getNodeType()==Node.TEXT_NODE && n.getTextContent().isBlank()) continue;
                if (!(n instanceof Element e) || !NS.equals(e.getNamespaceURI()) || !FIELDS.contains(e.getLocalName()))
                    throw new IllegalArgumentException();
                for (Node child=e.getFirstChild();child!=null;child=child.getNextSibling())
                    if (child.getNodeType()!=Node.TEXT_NODE) throw new IllegalArgumentException();
                if ("InstdAmt".equals(e.getLocalName()) && !"EUR".equals(e.getAttribute("Ccy")))
                    throw new IllegalArgumentException();
                if (values.putIfAbsent(e.getLocalName(),e.getTextContent().strip())!=null)
                    throw new IllegalArgumentException();
            }
            if (!values.keySet().equals(FIELDS)) throw new IllegalArgumentException();
            String ack=values.get("AcknowledgeDiscrepancy");
            if (!Set.of("true","false").contains(ack)) throw new IllegalArgumentException();
            String amount=values.get("InstdAmt");
            if (!amount.matches("[0-9]{1,16}(\\.[0-9]{1,2})?")) throw new IllegalArgumentException();
            UUID id = UUID.fromString(values.get("EndToEndId"));
            if (!id.toString().equalsIgnoreCase(values.get("EndToEndId"))) throw new IllegalArgumentException();
            return new EuroPaymentController.Instruction(id,
                    values.get("DebtorIBAN"),values.get("CreditorIBAN"),values.get("CreditorName"),
                    new BigDecimal(amount),Boolean.parseBoolean(ack));
        } catch (Exception e) {
            throw new InvalidMoneyAmountException("Invalid local EUR credit transfer XML");
        }
    }
}
