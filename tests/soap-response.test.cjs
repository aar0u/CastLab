const assert = require('node:assert/strict');
const {XMLParser} = require('fast-xml-parser');

const parser = new XMLParser({removeNSPrefix: true});
for (const [envelope, action] of [['s', 'u'], ['SOAP-ENV', 'u'], ['soap', 'ns1']]) {
    const xml = `<${envelope}:Envelope xmlns:${envelope}="http://schemas.xmlsoap.org/soap/envelope/">
        <${envelope}:Body>
            <${action}:GetTransportInfoResponse xmlns:${action}="urn:schemas-upnp-org:service:AVTransport:1">
                <CurrentTransportState>PLAYING</CurrentTransportState>
            </${action}:GetTransportInfoResponse>
        </${envelope}:Body>
    </${envelope}:Envelope>`;
    assert.equal(parser.parse(xml).Envelope.Body.GetTransportInfoResponse.CurrentTransportState, 'PLAYING');
}

const xml = `<Envelope xmlns="http://schemas.xmlsoap.org/soap/envelope/">
    <Body><StopResponse xmlns="urn:schemas-upnp-org:service:AVTransport:1"/></Body>
</Envelope>`;
assert.ok(parser.parse(xml).Envelope.Body.StopResponse !== undefined);
