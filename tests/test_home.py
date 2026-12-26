"""Run with: pip install playwright && playwright install chromium && python tests/test_home.py."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json
import os

assets = Path(__file__).resolve().parents[1] / 'app/src/main/assets'
home = 'https://appassets.androidplatform.net/assets/home/index.html'
cases = []
errors = []

with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=os.environ.get('CHROME_BIN'))
    page = browser.new_page()
    page.route('https://appassets.androidplatform.net/assets/**',
               lambda route: route.fulfill(path=str(assets / route.request.url.split('/assets/')[1])))
    page.on('pageerror', lambda error: errors.append(str(error)))

    for width, height in [(960, 486), (640, 306)]:
        page.set_viewport_size({'width': width, 'height': height})
        for lang in ['fa', 'en']:
            for direction in ['rtl', 'ltr']:
                for theme in ['light', 'dark']:
                    page.goto(home)
                    page.evaluate('window.sent=[]; window.RahaHome={postMessage:s=>sent.push(JSON.parse(s))}')
                    data = {
                        'lang': lang, 'dir': direction, 'theme': theme,
                        'favorites': [{'title':'Test <safe>', 'url':f'https://example.com/{i}'} for i in range(24)],
                        'history': [{'title':f'Visit {i}', 'url':f'https://example.org/{i}'} for i in range(10)]
                    }
                    page.evaluate('d=>RahaHomePage.render(d)', data)
                    assert page.locator('#favorites .card').count() == 24
                    assert page.locator('#favorites .card .name').first.inner_text() == 'Test <safe>'
                    assert page.locator('#favorites .card').first.bounding_box()['y'] < height, (width, lang, direction, theme, page.locator('#favorites .card').first.bounding_box())
                    assert page.locator('#history .card').count() == 4
                    assert page.locator('html').get_attribute('dir') == direction
                    assert page.locator('html').get_attribute('lang') == lang
                    assert page.locator('body').evaluate("e=>getComputedStyle(e).backgroundColor") == (
                        'rgb(243, 246, 250)' if theme == 'light' else 'rgb(13, 21, 33)')
                    assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
                    assert page.evaluate("document.fonts.ready.then(()=>[...document.fonts].some(f=>f.family==='Vazirmatn' && f.status==='loaded'))")
                    page.get_by_role('button', name='Google', exact=True).click()
                    assert page.evaluate('sent.at(-1).value') == 'https://www.google.com'

                    page.evaluate("document.querySelector('#q').focus(); RahaHomePage.remote('ok')")
                    assert page.evaluate('sent.at(-1).action') == 'keyboard'
                    page.evaluate("RahaHomePage.remote(document.documentElement.dir==='rtl'?'left':'right')")
                    assert page.evaluate('document.activeElement.id') == 'voice'
                    page.evaluate("RahaHomePage.remote('ok')")
                    assert page.evaluate('sent.at(-1).action') == 'voice'
                    page.evaluate("RahaHomePage.remote('down')")
                    assert page.evaluate("document.activeElement.matches('.quick .card')")
                    for _ in range(2):
                        page.evaluate("RahaHomePage.remote('down')")
                        if page.evaluate("document.activeElement.matches('#favorites .card')"):
                            break
                    assert page.evaluate("document.activeElement.matches('#favorites .card')")

                    page.locator('#historyMore').click()
                    assert page.locator('#history .card').count() == 10
                    page.locator('#history .card').last.click()
                    assert page.evaluate('sent.at(-1).value') == 'https://example.org/9'
                    page.locator('#historyMore').click()
                    assert page.locator('#history .card').count() == 4
                    page.locator('#q').fill('Raha')
                    page.locator('#q').press('Enter')
                    assert page.evaluate('sent.at(-1)') == {'action':'search', 'value':'Raha'}
                    page.evaluate('d=>RahaHomePage.render({...d,history:[]})', data)
                    assert page.locator('#recent').is_hidden()
                    data["watch"] = [{"title": "Episode", "url":"0", "duration":5000, "position":2000}]
                    page.evaluate('d=>RahaHomePage.render(d)',data)
                    page.locator('#watch .card').click()
                    assert page.evaluate("sent.at(-1)") == {"action":"watch","value":"0"}
                    page.evaluate('d=>RahaHomePage.render({...d,private:true,shortcuts:false})',data)
                    assert page.locator('#watch .card').count() == 0
                    assert page.locator('#history .card').count() == 0
                    assert page.locator('#quickSection').is_hidden()
                    cases.append(f'{width}/{lang}/{direction}/{theme}')
    browser.close()

assert not errors, errors
print(json.dumps({'passed': cases, 'javascript_errors': errors}, ensure_ascii=False))
