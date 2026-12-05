"""Run with: pip install playwright && playwright install chromium && python tests/test_home.py"""
from pathlib import Path
from playwright.sync_api import sync_playwright
import json, os
root=Path(__file__).resolve().parents[1]
assets=root/'app/src/main/assets'
results=[]
with sync_playwright() as p:
    browser=p.chromium.launch(headless=True,args=['--no-sandbox'],executable_path=os.environ.get('CHROME_BIN'))
    page=browser.new_page(viewport={'width':960,'height':540})
    page.route('https://appassets.androidplatform.net/assets/**',lambda route:route.fulfill(path=str(assets/route.request.url.split('/assets/')[1])))
    errors=[]
    page.on('pageerror',lambda error:errors.append(str(error)))
    for lang in ['fa','en']:
      for direction in ['rtl','ltr']:
       for theme in ['light','dark']:
        page.goto('https://appassets.androidplatform.net/assets/home/index.html')
        page.evaluate('window.sent=[]; window.RahaHome={postMessage:s=>sent.push(JSON.parse(s))}')
        data={'lang':lang,'dir':direction,'theme':theme,'favorites':[{'title':'Test <safe>','url':'https://example.com'}]*24,'history':[{'title':'Recent','url':'https://example.org'}]*10}
        page.evaluate('d=>RahaHomePage.render(d)',data)
        assert page.locator('#history .card').count()==10
        assert page.locator('#favorites .card').count()==24
        page.get_by_role('button',name='Google',exact=True).click()
        assert page.evaluate('sent.at(-1).value')=='https://www.google.com'
        page.locator('#history .card').last.click()
        assert page.evaluate('sent.at(-1).value')=='https://example.org'
        assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
        page.locator('#q').fill('Raha')
        page.locator('#q').press('Enter')
        assert page.evaluate('sent.at(-1).action')=='search'
        assert page.evaluate('sent.at(-1).value')=='Raha'
        assert page.evaluate('document.fonts.check("16px Vazirmatn")')
        results.append(lang+'/'+direction+'/'+theme)
        if direction==('rtl' if lang=='fa' else 'ltr') and theme=='dark':
            page.evaluate('scrollTo(0,0)');page.screenshot(path=str(root/'store-assets/screenshots'/('home-'+lang+'.png')))
    browser.close()
assert not errors,errors
print(json.dumps({'passed':results,'javascript_errors':errors},ensure_ascii=False))
